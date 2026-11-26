# Build stage: Maven + JDK 21. Dependencies are resolved in a separate layer, so rebuilding after
# a code change does not download them again.
FROM maven:3.9.12-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
# tests need Docker (Testcontainers) and run with `mvn test` on the host
RUN mvn -q -B package -DskipTests

# Runtime stage: JRE only, non-root user.
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
EXPOSE 8080
# heap follows the container memory limit
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=10 \
    CMD wget -qO- http://localhost:8080/actuator/health/readiness || exit 1
# exec form: java gets SIGTERM directly and shuts down gracefully
ENTRYPOINT ["java", "-jar", "app.jar"]
