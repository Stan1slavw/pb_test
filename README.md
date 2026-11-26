# Wallet service

Сервіс гаманців: платежі (поповнення, списання, переказ) у два кроки «створити → підтвердити»
і заявки на фінансування з автоматичним та ручним створенням платежів за графіком.

Стек: Java 21+, Spring Boot 4.2, Spring Data JPA, PostgreSQL 17, Flyway, Testcontainers.

## Запуск

Достатньо Docker:

```bash
docker compose up -d --build    # PostgreSQL + сервіс на http://localhost:8080
```

Перша збірка образу триває 2–3 хвилини (Maven завантажує залежності), далі — секунди.
Сервіс готовий, коли `docker compose ps` показує `wallets-app ... (healthy)`.

Для розробки (Java 21+, Maven 3.9+): лише БД у Docker, сервіс — з IDE або Maven:

```bash
docker compose up -d postgres   # PostgreSQL на localhost:5433
mvn spring-boot:run             # сервіс на http://localhost:8080
```

Під час старту Flyway створює схему і демо-дані:

| Гаманець | Власник | Баланс   |
|---------:|---------|---------:|
| 1        | Alice   | 10000.00 |
| 2        | Bob     | 5000.00  |
| 3        | Carol   | 2500.00  |
| 4        | Dave    | 0.00     |
| 5        | Eve     | 150.00   |

| Заявка | Звідки → куди | Графік                                          | Навіщо                                   |
|-------:|---------------|-------------------------------------------------|------------------------------------------|
| 1      | 1 → 2         | вчора 1000, сьогодні 1000, +30 днів 1000        | автомат створить 2 платежі протягом хвилини |
| 2      | 2 → 3         | +7 днів 500, +37 днів 500                       | ручне створення платежу раніше дати      |
| 3      | 5 → 4         | +10 днів 1000                                   | підтвердження впаде: бракує коштів       |
| 4      | 3 → 1         | +14 днів 300                                    | `FULLY_PAID` за два запити               |

Автоматичний режим запускається щохвилини (`app.funding.auto-payments.cron`), щоб це було видно одразу.

Дати графіка рахуються від «сьогодні» у часовому поясі застосунку (`app.zone-id`), а не БД.
Демо-дані додаються лише в порожню БД.

Почати з чистої БД: `docker compose down -v && docker compose up -d --build`.

## Happy flow у Swagger UI

Основний сценарій без помилок: автоматичний режим, проведення платежів, поповнення і ручний режим
до повної оплати заявки. Займає 3–4 хвилини, потрібна чиста БД.

Відкрийте http://localhost:8080/swagger-ui.html. Кожен запит: розгорнути рядок → **Try it out** →
заповнити поля → **Execute**; відповідь — у блоці **Server response**.

**1. Демо-дані на місці.** `GET /api/wallets` → 5 гаманців: 10000, 5000, 2500, 0, 150.

**2. Автомат створив платежі за графіком.** Зачекайте хвилину після старту.
`GET /api/funding-requests/{id}`, id = `1` → у пунктах 1 (вчора) і 2 (сьогодні) `paymentId` 1 і 2,
`paymentOrigin: AUTO`, `paid: false`; у пункту 3 (через 30 днів) платежу ще немає. Статус заявки —
`APPROVED`: платежі створені, але гроші ще не рухались.

**3. Проводимо автоплатежі.** `POST /api/payments/{id}/confirm` для id `1`, потім `2` → `"status": "POSTED"`.
- `GET /api/funding-requests/{id}`, id = `1` → `PARTIALLY_PAID`, пункти 1–2 `paid: true`;
- `GET /api/wallets/{id}`: гаманець 1 (Alice) — 8000, гаманець 2 (Bob) — 7000.

**4. Поповнення гаманця.** `POST /api/payments/top-ups`, `Idempotency-Key` = будь-який рядок
(наприклад `test-1`), тіло `{"walletId": 4, "amount": 500}` → `201`, платіж 3, `CREATED`.
- `GET /api/wallets/{id}`, id = `4` → баланс ще 0: створений платіж гроші не рухає;
- `POST /api/payments/{id}/confirm`, id = `3` → `POSTED`; гаманець 4 — 500.

**5. Ручний режим до повної оплати.** Єдиний пункт заявки 4 настане через 14 днів, але вручну його
можна оплатити вже зараз.
- `POST /api/funding-requests/{id}/items/{itemId}/payment`, id = `4`, itemId = `7` → `201`, платіж 4, `CREATED`;
- `POST /api/payments/{id}/confirm`, id = `4` → `POSTED`;
- `GET /api/funding-requests/{id}`, id = `4` → **`FULLY_PAID`**, пункт 7 `MANUAL`, `paid: true`;
- гаманець 3 (Carol) — 2200, гаманець 1 (Alice) — 8300.

Номери платежів (1–4) збігаються, якщо кроки виконано по черзі на чистій БД; інакше беріть `id` з відповіді.

## Перевірити всі правила за 5 хвилин

Сценарій для чистої БД (`docker compose down -v && docker compose up -d --build`).
Кроки виконуються по черзі: id платежів 1–6 вийдуть саме такими.

**0. Автоматичний режим.** Протягом хвилини після старту автомат створює платежі 1 і 2 для пунктів 1 і 2
заявки 1 (прострочений і сьогоднішній). Пункт 3 ще не настав, тому платежу для нього немає.

```bash
curl localhost:8080/api/funding-requests/1
# schedule: item 1 → paymentId 1, AUTO; item 2 → paymentId 2, AUTO; item 3 → paymentId null
# status: APPROVED (платежі створені, але гроші не рухались)
```

**1. По пункту не більше одного платежу.** Платіж по пункту 1 вже створив автомат, тому вручну його не створити.

```bash
curl -X POST localhost:8080/api/funding-requests/1/items/1/payment   # 409 SCHEDULE_ITEM_ALREADY_HAS_PAYMENT
```

**2. Підтвердження рухає гроші й оновлює статус заявки.** Повторне підтвердження нічого не змінює.

```bash
curl -X POST localhost:8080/api/payments/1/confirm    # 200, status POSTED
curl localhost:8080/api/funding-requests/1            # status PARTIALLY_PAID, item 1 paid: true
curl localhost:8080/api/wallets/1                     # Alice 9000.00
curl localhost:8080/api/wallets/2                     # Bob 6000.00
curl -X POST localhost:8080/api/payments/1/confirm    # 200, той самий платіж; Alice так само 9000.00
```

**3. Призупинена заявка: платежі не створюються й не підтверджуються.**

```bash
curl -X POST localhost:8080/api/funding-requests/1/suspend           # 200, status SUSPENDED
curl -X POST localhost:8080/api/payments/2/confirm                   # 422 FUNDING_REQUEST_SUSPENDED
curl -X POST localhost:8080/api/funding-requests/1/items/3/payment   # 422 FUNDING_REQUEST_SUSPENDED
curl -X POST localhost:8080/api/funding-requests/1/resume            # 200, status PARTIALLY_PAID (відновлено)
```

**4. Ручний режим раніше дати пункту, до `FULLY_PAID`.** Пункт 7 настане через 14 днів.

```bash
curl -X POST localhost:8080/api/funding-requests/4/items/7/payment   # 201, платіж 3, CREATED
curl -X POST localhost:8080/api/funding-requests/4/items/7/payment   # 201, той самий платіж 3 (повтор)
curl -X POST localhost:8080/api/payments/3/confirm                   # 200, POSTED
curl localhost:8080/api/funding-requests/4                           # status FULLY_PAID, item 7 MANUAL, paid
curl -X POST localhost:8080/api/funding-requests/4/suspend           # 422 FUNDING_REQUEST_FULLY_PAID
```

**5. Баланс не стає від'ємним.**

```bash
curl -X POST localhost:8080/api/funding-requests/3/items/6/payment   # 201, платіж 4 на 1000.00
curl -X POST localhost:8080/api/payments/4/confirm                   # 422 INSUFFICIENT_FUNDS
curl localhost:8080/api/wallets/5                                    # Eve 150.00, без змін
curl localhost:8080/api/payments/4                                   # status CREATED: можна підтвердити пізніше
```

**6. Ідемпотентність створення платежу.**

```bash
T='{"sourceWalletId":2,"targetWalletId":4,"amount":100.00}'
curl -X POST localhost:8080/api/payments/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-1' -d "$T"
# 201, платіж 5
curl -X POST localhost:8080/api/payments/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-1' -d "$T"
# 201, той самий платіж 5
curl -X POST localhost:8080/api/payments/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-1' \
  -d '{"sourceWalletId":2,"targetWalletId":4,"amount":999.00}'
# 409 IDEMPOTENCY_KEY_REUSED
```

Ще простіше перевірити все це у Swagger UI: http://localhost:8080/swagger-ui.html.

## Тести

```bash
mvn test
```

Потрібні Java 21+, Maven 3.9+ і запущений Docker: інтеграційні тести самі піднімають PostgreSQL
через Testcontainers (`docker compose` для тестів не потрібен).

## API

Опис API і консоль для запитів — Swagger UI: http://localhost:8080/swagger-ui.html
(OpenAPI JSON: `/v3/api-docs`).

Усі помилки повертаються у форматі RFC 9457 (`application/problem+json`):
`400` невалідний запит, `404` не знайдено, `409` конфлікт (пункт уже має платіж, idempotency key
використано для іншого платежу), `422` порушено бізнес-правило (бракує коштів, заявка призупинена),
`503` ресурс зайнятий (тайм-аут блокування після внутрішніх повторів або немає вільного з'єднання з БД) —
приходить із заголовком `Retry-After`, запит можна безпечно повторити.
Поле `code` — стабільний машинний код помилки, `requestId` — ідентифікатор запиту для пошуку в логах:

```json
{"status":422,"title":"Unprocessable Content","code":"INSUFFICIENT_FUNDS","detail":"Insufficient funds in wallet 5",
 "requestId":"3f0c8f9e-5a49-4d0e-9a57-9c1f3c2f6b11"}
```

Коди: `VALIDATION_ERROR`, `MALFORMED_REQUEST`, `WALLET_NOT_FOUND`, `PAYMENT_NOT_FOUND`,
`FUNDING_REQUEST_NOT_FOUND`, `SCHEDULE_ITEM_NOT_FOUND`, `INSUFFICIENT_FUNDS`, `IDEMPOTENCY_KEY_REUSED`,
`FUNDING_REQUEST_SUSPENDED`, `FUNDING_REQUEST_FULLY_PAID`, `SCHEDULE_ITEM_ALREADY_HAS_PAYMENT`,
`RESOURCE_BUSY`, `CONFLICT`, `INTERNAL_ERROR`.

Помилка валідації перелічує всі порушені правила:

```json
{"status":400,"title":"Bad Request","code":"VALIDATION_ERROR","detail":"Validation failure",
 "errors":[{"field":"targetWalletId","message":"must differ from sourceWalletId"}]}
```

Правила: `amount` — від 0.01, не більше 2 знаків після коми і 17 цілих; id гаманців обов'язкові,
у переказі — різні; `Idempotency-Key` — обов'язковий, непорожній, до 100 символів;
`ownerName` — непорожній, до 200 символів.

### Гаманці

```bash
curl localhost:8080/api/wallets                 # список, ?page=0&size=20
curl localhost:8080/api/wallets/1
curl localhost:8080/api/wallets/1/entries       # виписка: кожна зміна балансу, нові першими, ?size=50
curl 'localhost:8080/api/wallets/1/entries?beforeId=120'   # наступна сторінка: beforeId = nextBeforeId
curl -X POST localhost:8080/api/wallets -H 'Content-Type: application/json' -d '{"ownerName":"Frank"}'
```

Виписка (keyset-пагінація: без `count(*)` і `OFFSET`, швидка й для кошелька з мільйонами записів;
`nextBeforeId` — `null` на останній сторінці):

```json
{"entries":[{"id":5,"paymentId":1,"kind":"PAYMENT","entryType":"DEBIT","amount":250.00,"balanceAfter":9750.00,
  "createdAt":"2026-11-26T11:08:47.493582Z"}],"nextBeforeId":null}
```

### Платежі

Створення платежу вимагає заголовок `Idempotency-Key`: повтор запиту з тим самим ключем
(наприклад, після тайм-ауту) повертає той самий платіж з тим самим `201`, а не створює новий;
той самий ключ з іншими даними — `409`. Ключ діє 30 днів
(`app.payments.idempotency-keys.ttl`), потім його забуває нічна задача.

Кожна відповідь має заголовок `X-Request-Id` (береться з запиту або генерується); він же є в кожному
рядку логу цього запиту.

```bash
# поповнення
curl -X POST localhost:8080/api/payments/top-ups \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: topup-001' \
  -d '{"walletId": 4, "amount": 100.00}'

# списання
curl -X POST localhost:8080/api/payments/withdrawals \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: withdraw-001' \
  -d '{"walletId": 1, "amount": 50.00}'

# переказ
curl -X POST localhost:8080/api/payments/transfers \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: transfer-001' \
  -d '{"sourceWalletId": 1, "targetWalletId": 3, "amount": 250.00}'

# підтвердження: лише тепер рухаються гроші (повторне підтвердження нічого не змінює)
curl -X POST localhost:8080/api/payments/1/confirm

curl localhost:8080/api/payments/1
```

Відповідь:

```json
{"id":1,"type":"TOP_UP","status":"POSTED","sourceWalletId":null,"targetWalletId":4,
 "amount":100.00,"createdAt":"2026-11-26T10:42:57.776589Z","postedAt":"2026-11-26T10:42:58.002818Z"}
```

### Заявки на фінансування

```bash
curl localhost:8080/api/funding-requests
curl localhost:8080/api/funding-requests/1      # графік: paymentId, paymentOrigin (AUTO/MANUAL), paid

# ручний режим: платіж по пункту 4 заявки 2 (дозволено й раніше дати пункту);
# повтор повертає той самий платіж, 409 — якщо платіж по пункту вже створив автомат
curl -X POST localhost:8080/api/funding-requests/2/items/4/payment
# далі платіж підтверджується як звичайний: POST /api/payments/{id}/confirm

curl -X POST localhost:8080/api/funding-requests/1/suspend
curl -X POST localhost:8080/api/funding-requests/1/resume
```

## Налаштування

| Змінна / властивість                    | За замовчуванням                          |
|-----------------------------------------|-------------------------------------------|
| `DB_HOST`, `DB_PORT`, `DB_NAME`         | `localhost`, `5433`, `wallets`            |
| `DB_USER`, `DB_PASSWORD`                | `wallets`, `wallets`                      |
| `APP_FLYWAY_LOCATIONS`                  | `classpath:db/migration,classpath:db/demo` (без демо-даних: `classpath:db/migration`) |
| `app.zone-id`                           | `Europe/Kyiv` — визначає, яка дата «сьогодні» для графіка |
| `app.funding.auto-payments.cron`        | `0 * * * * *` (`-` вимикає автомат)       |
| `DB_POOL_SIZE`                          | `20` — з'єднань з БД, це і є межа паралельної роботи з БД |
| `DB_CONNECTION_TIMEOUT_MS`              | `3000` — скільки запит чекає вільне з'єднання, далі `503` |
| `DB_LOCK_TIMEOUT`                       | `2s` — очікування блокування рядка (до 2 внутрішніх повторів) |
| `app.payments.idempotency-keys.ttl`     | `30d`; очищення — `cleanup-cron` `0 30 3 * * *` |
| `spring.threads.virtual.enabled`        | `true` — віртуальні потоки (тому потрібна Java 21+) |

## Моніторинг

- `GET /actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` — для балансувальника / Kubernetes.
- `GET /actuator/prometheus` — метрики: стандартні (HTTP, JVM, пул HikariCP) і бізнесові:
  `payments_creations_total{type}`, `payments_posted_total{type}`, `payments_confirmation_rejected_total{code}`,
  `db_transient_failures_retried_total`, `funding_auto_payments_creations_total`,
  `funding_auto_payments_failed_total`, `payments_idempotency_keys_expired_total`.
- `monitoring/alerts.yml` — правила алертів Prometheus: збої автомата, частка `503`, черга до пулу з'єднань,
  конкуренція за блокування.
