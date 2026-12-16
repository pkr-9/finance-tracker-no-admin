package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.EmailSender;
import com.tracker.finance.shared.errors.PlatformException;
import java.util.List;
import java.util.Map;
import org.springframework.web.client.RestClient;
public final class ResendEmailSender implements EmailSender {
    private final RestClient client;
    private final String from;
    public ResendEmailSender(RestClient client, String from) { this.client=client; this.from=from; }
    private record Receipt(String id) {}
    @Override public String send(Message message) {
        try {
            Receipt receipt=client.post().uri("/emails").header("Idempotency-Key",message.deliveryId().toString())
                    .body(Map.of("from",from,"to",List.of(message.recipient()),"subject",message.subject(),"text",message.text()))
                    .retrieve().body(Receipt.class);
            if (receipt==null || receipt.id()==null || !receipt.id().matches("[a-zA-Z0-9_-]{1,128}")) throw PlatformException.unavailable("MAIL_UNCERTAIN");
            return receipt.id();
        } catch (org.springframework.web.client.HttpClientErrorException ex) {
            if (ex.getStatusCode().value()==429) throw PlatformException.unavailable("MAIL_RATE_LIMITED");
            throw new PlatformException(422,"MAIL_REJECTED","Email delivery could not be completed.");
        } catch (org.springframework.web.client.RestClientException ex) { throw PlatformException.unavailable("MAIL_UNCERTAIN"); }
    }
}
