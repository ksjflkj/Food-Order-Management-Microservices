package com.foodorder.seckill.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class NormalizedReasonValidator implements ConstraintValidator<NormalizedReason, String> {
    private int max;
    private boolean required;

    @Override
    public void initialize(NormalizedReason constraint) {
        max = constraint.max();
        required = constraint.required();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        String normalized = SeckillReasonNormalizer.normalize(value);
        if (normalized == null) return !required;
        return SeckillReasonNormalizer.codePointLength(normalized) <= max;
    }
}
