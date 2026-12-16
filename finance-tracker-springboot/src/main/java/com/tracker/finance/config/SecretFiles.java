package com.tracker.finance.config;
import java.nio.file.*;
import java.util.*;
public final class SecretFiles {
    private SecretFiles() {}
    public static String read(String path) {
        try {
            if (path==null || path.isBlank() || Files.size(Path.of(path))>16384) throw new IllegalArgumentException();
            String value=Files.readString(Path.of(path)).strip();
            if (value.isEmpty()) throw new IllegalArgumentException();
            return value;
        } catch (Exception ex) { throw new IllegalStateException("Required secret file is missing or invalid"); }
    }
    public static byte[] key(String path) {
        try { byte[] value=Base64.getDecoder().decode(read(path)); if(value.length!=32) throw new IllegalArgumentException(); return value; }
        catch (IllegalArgumentException ex) { throw new IllegalStateException("Invalid 256-bit key file"); }
    }
    public static Properties properties(String path) {
        try { Properties props=new Properties(); props.load(new java.io.StringReader(read(path))); return props; }
        catch (java.io.IOException ex) { throw new IllegalStateException("Invalid secret configuration"); }
    }
}
