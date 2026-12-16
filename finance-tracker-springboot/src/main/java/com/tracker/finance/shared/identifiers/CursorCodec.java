package com.tracker.finance.shared.identifiers;
import com.tracker.finance.shared.errors.PlatformException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Scope must include actor visibility, workspace, filters AND sort. Cursors are opaque, not encrypted. */
public final class CursorCodec {
    private final byte[] key;
    private final Clock clock;
    public CursorCodec(byte[] key, Clock clock) {
        if (key.length < 32) throw new IllegalArgumentException("Cursor key must be at least 32 bytes");
        this.key = key.clone(); this.clock = clock;
    }
    public static int limit(Integer requested) {
        if (requested == null) return 50;
        if (requested < 1 || requested > 100) throw PlatformException.invalid("INVALID_PAGE_SIZE");
        return requested;
    }
    public String encode(String scope, String position) {
        if (position == null || position.length() > 256 || position.contains("\n")) throw new IllegalArgumentException("Invalid cursor position");
        String payload = (clock.instant().getEpochSecond() + 3600) + "\n" + position;
        return b64(payload.getBytes(StandardCharsets.UTF_8)) + "." + b64(sign(scope, payload));
    }
    public String decode(String scope, String cursor) {
        try {
            if (cursor == null || cursor.length() > 1024) throw new IllegalArgumentException();
            String[] parts = cursor.split("\\.", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(sign(scope, payload), Base64.getUrlDecoder().decode(parts[1]))) throw new IllegalArgumentException();
            String[] fields = payload.split("\n", -1);
            if (fields.length != 2 || fields[1].length() > 256 || Long.parseLong(fields[0]) <= clock.instant().getEpochSecond()) throw new IllegalArgumentException();
            return fields[1];
        } catch (IllegalArgumentException ex) { throw PlatformException.invalid("INVALID_CURSOR"); }
    }
    private String b64(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private byte[] sign(String scope, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(("cursor\n" + scope.length() + ":" + scope + "\n" + payload).getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
}
