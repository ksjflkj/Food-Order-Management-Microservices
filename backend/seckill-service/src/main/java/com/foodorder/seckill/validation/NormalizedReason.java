package com.foodorder.seckill.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(NormalizedReason.List.class)
@Constraint(validatedBy = NormalizedReasonValidator.class)
public @interface NormalizedReason {
    String message() default "审核意见不能超过500字";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    int max() default 500;

    boolean required() default false;

    @Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @interface List {
        NormalizedReason[] value();
    }
}
