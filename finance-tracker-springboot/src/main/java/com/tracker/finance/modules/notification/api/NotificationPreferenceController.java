package com.tracker.finance.modules.notification.api;

import com.tracker.finance.modules.notification.application.NotificationPreferences;
import com.tracker.finance.modules.notification.application.NotificationPreferenceService;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.EntityTags;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1/notification-preferences")
public final class NotificationPreferenceController {
    private final NotificationPreferenceService preferences;
    public NotificationPreferenceController(NotificationPreferenceService preferences) { this.preferences = preferences; }

    @GetMapping @Operation(operationId="PREF-GET", summary="Read your optional notification preferences")
    public ResponseEntity<NotificationPreferences.View> get() {
        return response(preferences.get());
    }

    @PatchMapping @Operation(operationId="PREF-UPDATE", summary="Update your optional notification preferences")
    public ResponseEntity<NotificationPreferences.View> update(@Valid @RequestBody NotificationPreferences.Patch patch,
            @RequestHeader(value="If-Match", required=false) String version, HttpServletRequest request) {
        return response(preferences.update(patch, version, UUID.fromString(String.valueOf(request.getAttribute("requestId")))));
    }

    private ResponseEntity<NotificationPreferences.View> response(NotificationPreferences.View view) {
        return ResponseEntity.ok().eTag(EntityTags.of(view.version())).body(view);
    }
}
