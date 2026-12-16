package com.tracker.finance.shared.identifiers;

import com.tracker.finance.shared.errors.PlatformException;

public final class EntityTags {
    private EntityTags() {}
    public static String of(long version) {
        if (version < 1) throw new IllegalArgumentException("Version must be positive");
        return "\"" + version + "\"";
    }
    public static long require(String header) {
        if (header == null) throw new PlatformException(428, "PRECONDITION_REQUIRED", "Refresh the resource and send its ETag.");
        if (!header.matches("\"[1-9][0-9]{0,18}\"")) throw PlatformException.invalid("INVALID_ETAG");
        try { return Long.parseLong(header.substring(1, header.length() - 1)); }
        catch (NumberFormatException ex) { throw PlatformException.invalid("INVALID_ETAG"); }
    }
    public static void check(String header, long current) {
        if (require(header) != current) throw new PlatformException(412, "STALE_VERSION", "The resource changed. Refresh before editing.");
    }
}
