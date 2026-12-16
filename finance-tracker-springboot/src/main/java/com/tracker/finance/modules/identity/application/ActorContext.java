package com.tracker.finance.modules.identity.application;

import java.util.UUID;

/** Call inside each sensitive command transaction; never trust a UUID from a request body.
 * Implementations lock identity before session metadata, rechecking revocation at the command boundary. */
public interface ActorContext {
    UUID requireUser();
    UUID requireVerified();
    UUID requireRecent();
}
