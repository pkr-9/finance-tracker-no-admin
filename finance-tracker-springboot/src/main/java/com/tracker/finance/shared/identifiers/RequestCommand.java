package com.tracker.finance.shared.identifiers;

import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.shared.errors.PlatformException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

/** RequestBoundaryFilter provides a bounded, replayable JSON stream. Never stores the raw body. */
public record RequestCommand(UUID key, String digest, String etag) {
    public static RequestCommand from(HttpServletRequest request) {
        String key=request.getHeader("Idempotency-Key");
        if(key==null) throw new PlatformException(400,"IDEMPOTENCY_KEY_REQUIRED","A command key is required.");
        try {
            return new RequestCommand(Identifiers.uuid(key),CommandExecutor.fingerprint(request.getMethod(),
                request.getRequestURI()+"\nIf-Match:"+request.getHeader("If-Match"),request.getInputStream().readNBytes(524289)),request.getHeader("If-Match"));
        } catch(java.io.IOException ex) { throw PlatformException.invalid("INVALID_BODY"); }
    }
}
