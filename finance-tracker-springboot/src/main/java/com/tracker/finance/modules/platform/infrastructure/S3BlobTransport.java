package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.shared.errors.PlatformException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

public final class S3BlobTransport implements BlobTransport {
    private final S3Client client;
    private final String bucket;
    public S3BlobTransport(S3Client client, String bucket) { this.client = client; this.bucket = bucket; }
    @Override public void put(String key, byte[] encrypted) {
        try { client.putObject(r -> r.bucket(bucket).key(key).contentType("application/octet-stream"), RequestBody.fromBytes(encrypted)); }
        catch (RuntimeException ex) { throw PlatformException.unavailable("STORAGE_UNAVAILABLE"); }
    }
    @Override public byte[] get(String key, int maximumBytes) {
        try (var stream = client.getObject(r -> r.bucket(bucket).key(key))) {
            if (stream.response().contentLength() > maximumBytes) throw PlatformException.unavailable("OBJECT_TOO_LARGE");
            byte[] bytes = stream.readNBytes(maximumBytes + 1);
            if (bytes.length > maximumBytes) throw PlatformException.unavailable("OBJECT_TOO_LARGE");
            return bytes;
        } catch (java.io.IOException | RuntimeException ex) { throw PlatformException.unavailable("STORAGE_UNAVAILABLE"); }
    }
    @Override public void delete(String key) {
        try { client.deleteObject(r -> r.bucket(bucket).key(key)); }
        catch (RuntimeException ex) { throw PlatformException.unavailable("STORAGE_UNAVAILABLE"); }
    }
}
