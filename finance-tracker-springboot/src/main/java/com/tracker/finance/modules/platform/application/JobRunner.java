package com.tracker.finance.modules.platform.application;

import com.tracker.finance.shared.errors.PlatformException;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;

/** Bounded workers; jobs hold a pool slot until they actually exit, even after interruption. */
public final class JobRunner implements AutoCloseable {
    private final JobStore store;
    private final List<JobHandler> handlers;
    private final Map<String, JobStore.Weight> types = new HashMap<>();
    private final ExecutorService workers = Executors.newFixedThreadPool(3);
    private final ScheduledExecutorService leases = Executors.newScheduledThreadPool(2);
    private final Semaphore light = new Semaphore(2), heavy = new Semaphore(1);
    private final AtomicBoolean closing = new AtomicBoolean();
    private final MeterRegistry metrics;
    private final java.util.function.BooleanSupplier ready;
    public JobRunner(JobStore store, List<JobHandler> handlers, MeterRegistry metrics) {
        this(store,handlers,metrics,()->true);
    }
    public JobRunner(JobStore store,List<JobHandler> handlers,MeterRegistry metrics,java.util.function.BooleanSupplier ready) {
        this.ready=ready;this.store = store; this.handlers = handlers.stream().sorted(Comparator.comparingInt(JobHandler::priority)).toList(); this.metrics = metrics;
        for (JobHandler handler : handlers) {
            if (types.put(com.tracker.finance.shared.identifiers.Identifiers.symbol(handler.type()), handler.weight()) != null)
                throw new IllegalArgumentException("Duplicate job handler");
        }
    }
    @Scheduled(fixedDelayString = "${app.jobs.poll-ms:1000}")
    public void tick() {
        if (closing.get() || !ready.getAsBoolean()) return;
        try {
            store.dispatchOutbox(types);
            for (JobHandler handler : handlers) {
                Semaphore capacity = handler.weight() == JobStore.Weight.HEAVY ? heavy : light;
                if (!capacity.tryAcquire()) continue;
                try {
                    Optional<JobStore.Lease> lease = store.claim(handler.type());
                    if (lease.isEmpty()) { capacity.release(); continue; }
                    workers.submit(() -> run(handler, lease.get(), capacity));
                } catch (RuntimeException ex) { capacity.release(); throw ex; }
            }
        } catch (RuntimeException ex) { metrics.counter("platform.dispatch.failures").increment(); }
    }
    private void run(JobHandler handler, JobStore.Lease lease, Semaphore capacity) {
        long started = System.nanoTime();
        Thread thread = Thread.currentThread();
        AtomicBoolean expired = new AtomicBoolean();
        ScheduledFuture<?> deadline = leases.schedule(() -> { expired.set(true); thread.interrupt(); }, 5, TimeUnit.MINUTES);
        ScheduledFuture<?> renew = leases.scheduleAtFixedRate(() -> {
            try { if (!expired.get() && store.renew(lease)) return; }
            catch (RuntimeException ignored) { /* Stop work if ownership cannot be established. */ }
            expired.set(true); thread.interrupt();
        }, 30, 30, TimeUnit.SECONDS);
        try {
            handler.handle(lease.payloadReference(), lease);
            if (expired.get()) store.fail(lease, true, "DEADLINE_EXCEEDED");
            else store.complete(lease);
        } catch (Exception ex) {
            boolean retryable = !(ex instanceof PlatformException p) || p.status() >= 500 || p.status() == 429;
            try { store.fail(lease, retryable, retryable ? "HANDLER_UNAVAILABLE" : "HANDLER_REJECTED"); }
            catch (RuntimeException ignored) { /* The expired lease is the durable recovery path. */ }
            metrics.counter("platform.job.failures", "outcome", retryable ? "retryable" : "terminal").increment();
        } finally {
            renew.cancel(false); deadline.cancel(false); Thread.interrupted(); capacity.release();
            // Handler types are registered at startup, never supplied by users.
            metrics.timer("platform.job.duration", "type", handler.type()).record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
        }
    }
    @Override public void close() {
        closing.set(true); workers.shutdownNow(); leases.shutdownNow();
        try { workers.awaitTermination(10, TimeUnit.SECONDS); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
    }
}
