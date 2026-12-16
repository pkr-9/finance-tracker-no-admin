package com.tracker.finance.shared.identifiers;

import com.tracker.finance.shared.errors.PlatformException;
import java.util.UUID;

public final class Identifiers {
    private Identifiers() {}
    public static UUID uuid(String value) {
        if (value == null || !value.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
            throw PlatformException.invalid("INVALID_IDENTIFIER");
        return UUID.fromString(value);
    }
    public static String symbol(String value) {
        if (value == null || !value.matches("[A-Z][A-Z0-9_]{0,63}")) throw new IllegalArgumentException("Invalid registered symbol");
        return value;
    }
}
