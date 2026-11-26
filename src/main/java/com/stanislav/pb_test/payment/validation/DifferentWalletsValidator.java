package com.stanislav.pb_test.payment.validation;

import com.stanislav.pb_test.payment.dto.TransferRequest;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class DifferentWalletsValidator implements ConstraintValidator<DifferentWallets, TransferRequest> {

    @Override
    public boolean isValid(TransferRequest request, ConstraintValidatorContext context) {
        // missing ids are reported by @NotNull, no need for a second error
        if (request == null || request.sourceWalletId() == null || request.targetWalletId() == null) {
            return true;
        }
        if (!request.sourceWalletId().equals(request.targetWalletId())) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("targetWalletId")
                .addConstraintViolation();
        return false;
    }
}
