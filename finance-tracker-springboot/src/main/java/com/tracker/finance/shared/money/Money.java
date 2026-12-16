package com.tracker.finance.shared.money;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.tracker.finance.shared.errors.PlatformException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import tools.jackson.databind.JsonNode;

/** INR amount; arithmetic never passes through floating point. Aggregates can exceed input limits. */
public record Money(BigDecimal value) {
    public Money {
        Objects.requireNonNull(value);
        value = value.setScale(2, RoundingMode.UNNECESSARY);
        if (value.precision() > 19) throw PlatformException.invalid("AMOUNT_OUT_OF_RANGE");
    }
    public static Money parse(String value) {
        if (value == null || !value.matches("-?(0|[1-9][0-9]{0,16})(\\.[0-9]{1,2})?"))
            throw PlatformException.invalid("INVALID_AMOUNT");
        return new Money(new BigDecimal(value));
    }
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Money fromJson(JsonNode node) {
        if (!node.isTextual()) throw PlatformException.invalid("AMOUNT_MUST_BE_STRING");
        return parse(node.asText());
    }
    public Money input(boolean allowZero, boolean signed) {
        if ((!signed && value.signum() < 0) || (!allowZero && value.signum() == 0)
                || value.abs().compareTo(new BigDecimal("999999999.99")) > 0)
            throw PlatformException.invalid("AMOUNT_OUT_OF_RANGE");
        return this;
    }
    public Money plus(Money other) { return new Money(value.add(other.value)); }
    public Money negate() { return new Money(value.negate()); }
    @JsonValue public String decimal() { return value.toPlainString(); }
}
