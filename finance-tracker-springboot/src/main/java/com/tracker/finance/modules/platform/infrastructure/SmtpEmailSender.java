package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.EmailSender;
import com.tracker.finance.shared.errors.PlatformException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
public final class SmtpEmailSender implements EmailSender {
    private final JavaMailSender sender;
    private final String from;
    public SmtpEmailSender(JavaMailSender sender, String from) { this.sender=sender; this.from=from; }
    @Override public String send(Message message) {
        SimpleMailMessage mail=new SimpleMailMessage(); mail.setFrom(from); mail.setTo(message.recipient()); mail.setSubject(message.subject()); mail.setText(message.text());
        try { sender.send(mail); return message.deliveryId().toString(); }
        catch (RuntimeException ex) { throw PlatformException.unavailable("MAIL_UNAVAILABLE"); }
    }
}
