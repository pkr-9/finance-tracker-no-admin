package com.tracker.finance.modules.platform.application;
import java.util.UUID;
public interface EmailSender {
    record Message(UUID deliveryId, String recipient, String subject, String text, boolean essential) {
        public Message {
            if (deliveryId == null || recipient == null || !recipient.matches("[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+") || recipient.length()>254
                    || subject == null || subject.isBlank() || subject.length()>200 || subject.contains("\r") || subject.contains("\n")
                    || text == null || text.length()>32_000) throw new IllegalArgumentException("Invalid email message");
        }
        @Override public String toString() { return "EmailMessage[redacted]"; }
    }
    /** Call after commit, through a durable job. A timeout can mean accepted delivery. */
    String send(Message message);
    default String sendRecovery(Message message) { return send(message); }
}
