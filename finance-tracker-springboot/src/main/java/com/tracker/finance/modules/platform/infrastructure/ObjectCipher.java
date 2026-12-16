package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.shared.errors.PlatformException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class ObjectCipher {
    private final Map<String, SecretKeySpec> keys;
    private final String active;
    private final SecureRandom random = new SecureRandom();
    public ObjectCipher(String active, Map<String, byte[]> material) {
        var copy = new java.util.HashMap<String, SecretKeySpec>();
        material.forEach((version, key) -> {
            if (!version.matches("[a-zA-Z0-9_-]{1,32}") || key.length != 32) throw new IllegalArgumentException("Invalid AES-256 key ring");
            copy.put(version, new SecretKeySpec(key.clone(), "AES"));
        });
        if (!copy.containsKey(active)) throw new IllegalArgumentException("Active encryption key missing");
        keys = Map.copyOf(copy); this.active = active;
    }
    public String activeVersion() { return active; }
    public byte[] encrypt(String version, String context, byte[] plain) {
        byte[] nonce = new byte[12]; random.nextBytes(nonce);
        byte[] encrypted = crypt(Cipher.ENCRYPT_MODE, version, context, nonce, plain);
        return ByteBuffer.allocate(4 + nonce.length + encrypted.length).putInt(0x50465431).put(nonce).put(encrypted).array();
    }
    /** doFinal verifies the tag before ANY plaintext is returned. No unauthenticated streaming. */
    public byte[] decrypt(String version, String context, byte[] envelope) {
        if (envelope.length < 32) throw PlatformException.unavailable("OBJECT_AUTHENTICATION_FAILED");
        ByteBuffer buffer = ByteBuffer.wrap(envelope);
        if (buffer.getInt() != 0x50465431) throw PlatformException.unavailable("OBJECT_AUTHENTICATION_FAILED");
        byte[] nonce = new byte[12]; buffer.get(nonce);
        byte[] encrypted = new byte[buffer.remaining()]; buffer.get(encrypted);
        return crypt(Cipher.DECRYPT_MODE, version, context, nonce, encrypted);
    }
    private byte[] crypt(int mode, String version, String context, byte[] nonce, byte[] bytes) {
        try {
            if (!keys.containsKey(version)) throw new java.security.InvalidKeyException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, keys.get(version), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(("PFT1\n" + version + "\n" + context).getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(bytes);
        } catch (java.security.GeneralSecurityException ex) { throw PlatformException.unavailable("OBJECT_AUTHENTICATION_FAILED"); }
    }
}
