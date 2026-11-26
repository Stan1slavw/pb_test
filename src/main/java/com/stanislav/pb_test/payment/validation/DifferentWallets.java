package com.stanislav.pb_test.payment.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * A transfer must go to another wallet. Class-level because it compares two fields;
 * the violation is reported on {@code targetWalletId}.
 */
@Documented
@Target(TYPE)
@Retention(RUNTIME)
@Constraint(validatedBy = DifferentWalletsValidator.class)
public @interface DifferentWallets {

    String message() default "must differ from sourceWalletId";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
