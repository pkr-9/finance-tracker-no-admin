package com.tracker.finance.modules.identity.infrastructure;
import com.tracker.finance.shared.errors.PlatformException;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
/** Two concurrent 19-MiB hashes per instance; no unbounded queue on the small launch host. */
public final class PasswordWorkBudget {
    private final Semaphore slots=new Semaphore(2);
    public <T> T perform(Supplier<T> work) {
        if(!slots.tryAcquire()) throw PlatformException.unavailable("AUTHENTICATION_BUSY");
        try {return work.get();} finally {slots.release();}
    }
}
