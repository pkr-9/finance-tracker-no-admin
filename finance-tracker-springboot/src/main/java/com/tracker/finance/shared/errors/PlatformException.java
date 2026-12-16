package com.tracker.finance.shared.errors;

/** Only constant codes and public guidance belong in this exception. Never include provider/SQL text. */
public final class PlatformException extends RuntimeException {
    private final int status;
    private final String code;
    public PlatformException(int status, String code, String guidance) {
        super(guidance);
        this.status = status;
        this.code = code;
    }
    public int status() { return status; }
    public String code() { return code; }
    public static PlatformException invalid(String code) {
        return new PlatformException(400, code, "Check the request and try again.");
    }
    public static PlatformException unavailable(String code) {
        return new PlatformException(503, code, "The service is temporarily unavailable. Try again later.");
    }
}
