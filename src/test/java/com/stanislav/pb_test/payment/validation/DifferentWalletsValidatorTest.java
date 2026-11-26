package com.stanislav.pb_test.payment.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.stanislav.pb_test.payment.dto.TransferRequest;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

/** Plain unit test: Bean Validation without Spring and without a database. */
class DifferentWalletsValidatorTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void transferToAnotherWalletIsValid() {
        assertThat(validator.validate(transfer(1L, 2L))).isEmpty();
    }

    @Test
    void transferToSameWalletIsReportedOnTargetWallet() {
        Set<ConstraintViolation<TransferRequest>> violations = validator.validate(transfer(7L, 7L));

        assertThat(violations).singleElement().satisfies(violation -> {
            assertThat(violation.getPropertyPath()).hasToString("targetWalletId");
            assertThat(violation.getMessage()).isEqualTo("must differ from sourceWalletId");
        });
    }

    @Test
    void missingWalletIsReportedOnlyByNotNull() {
        Set<ConstraintViolation<TransferRequest>> violations = validator.validate(transfer(1L, null));

        assertThat(violations).singleElement().satisfies(violation ->
                assertThat(violation.getConstraintDescriptor().getAnnotation())
                        .isInstanceOf(jakarta.validation.constraints.NotNull.class));
    }

    private static TransferRequest transfer(Long source, Long target) {
        return new TransferRequest(source, target, new BigDecimal("10.00"));
    }
}
