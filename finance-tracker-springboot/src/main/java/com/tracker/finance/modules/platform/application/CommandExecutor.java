package com.tracker.finance.modules.platform.application;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.identifiers.Identifiers;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.transaction.support.TransactionSynchronizationManager;
/** Domain authorization is mandatory on every execution, including replays. Effects and receipts share one transaction. */
public interface CommandExecutor {
    public record Intent(UUID actor, UUID key, String operation, UUID workspace, String digest) {
        public Intent {
            Objects.requireNonNull(actor); Objects.requireNonNull(key); Identifiers.symbol(operation);
            if (digest == null || !digest.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid request digest");
        }
    }
    public record Result(ResourceReference resource, boolean replay) {}
    Result execute(Intent intent, Runnable authorize, Supplier<ResourceReference> command);
    public static String fingerprint(String method, String path, byte[] exactBody) {
        byte[] prefix = (method + "\n" + path + "\n").getBytes(StandardCharsets.UTF_8);
        ByteBuffer bytes = ByteBuffer.allocate(prefix.length + exactBody.length).put(prefix).put(exactBody);
        return HexFormat.of().formatHex(hash(bytes.array()));
    }
    private static byte[] hash(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    public static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("A business transaction is required");
    }
}
