package com.tracker.finance.shared.errors;
import java.lang.annotation.*;
/** Add to v1 controllers to opt into the stable target error contract. */
@Target(ElementType.TYPE) @Retention(RetentionPolicy.RUNTIME)
public @interface TargetApi {}
