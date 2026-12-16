package com.tracker.finance.modules.workspace.application;

import java.time.Instant;
import java.util.*;

public interface NotificationAudience {
    record Member(UUID user, long version) {}
    List<Member> members(UUID workspace, Instant at);
    boolean current(UUID workspace, UUID user, long version);
}
