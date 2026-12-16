package com.tracker.finance;

import com.tracker.finance.modules.privacy.application.DeletionManifest.Entry;
import com.tracker.finance.modules.privacy.domain.PrivacyDates;
import com.tracker.finance.modules.privacy.infrastructure.FileDeletionManifest;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class DeletionManifestTest {
    @TempDir Path root;
    final Instant requested=Instant.parse("2026-12-03T00:00:00Z");
    FileDeletionManifest store;
    @BeforeEach void setup()throws Exception {
        Files.writeString(root.resolve("manifest-v1"),"finance-deletion-manifest-v1:NEW");
        store=new FileDeletionManifest(root,new ObjectCipher("test",Map.of("test",new byte[32])),JsonMapper.builder().findAndAddModules().build());
    }
    Entry pending(){return new Entry(UUID.randomUUID(),UUID.randomUUID(),"USER",requested,requested,requested.plus(Duration.ofDays(30)),null);}
    Entry complete(Entry e,Instant completed){return new Entry(e.subject(),e.request(),e.kind(),e.requestedAt(),e.readableUntil(),e.purgeDueAt(),completed);}
    Path file(Entry e){return root.resolve(e.kind()+"-"+e.subject()+".entry");}
    @Test void encryptedVerifiedWritesAreIdempotentAndCompletionNeverRegresses()throws Exception {
        var e=pending();assertThat(store.record(e)).isEqualTo(e);assertThat(store.entries()).containsExactly(e);
        assertThat(Files.readString(file(e))).doesNotContain(e.request().toString(),requested.toString(),"requestedAt");
        var done=complete(e,requested.plus(Duration.ofDays(4)));assertThat(store.record(done)).isEqualTo(done);
        assertThat(store.record(e)).isEqualTo(done);assertThat(store.record(complete(e,requested.plus(Duration.ofDays(5))))).isEqualTo(done);
        assertThatThrownBy(()->store.record(new Entry(e.subject(),UUID.randomUUID(),e.kind(),requested,requested,e.purgeDueAt(),null))).hasMessageContaining("mismatch");
    }
    @Test void expiryUsesCompletedDateAndNeverDropsPendingRequests(){
        var pending=store.record(pending());var done=store.record(complete(pending(),requested.plus(Duration.ofDays(10))));
        store.expire(requested.plus(Duration.ofDays(42)));assertThat(store.entries()).containsExactlyInAnyOrder(pending,done);
        store.expire(done.completedAt().plus(Duration.ofDays(42)));assertThat(store.entries()).containsExactly(pending);
        store.expire(requested.plus(Duration.ofDays(1000)));assertThat(store.entries()).containsExactly(pending);
    }
    @Test void missingCatalogOrRecordFailsClosedRatherThanAssumingEmpty()throws Exception {
        var e=store.record(pending());Files.delete(file(e));assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
        Files.delete(root.resolve("catalog-v1"));assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
    }
    @Test void missingRootMarkerAndTamperedCiphertextAreRejected()throws Exception {
        Files.delete(root.resolve("manifest-v1"));assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
        Files.writeString(root.resolve("manifest-v1"),"finance-deletion-manifest-v1:NEW");var e=store.record(pending());
        Files.writeString(file(e),"test\nAAAA");assertThatThrownBy(store::entries).hasMessageContaining("verification");
    }
    @Test void wrongKeyAndConcurrentWriterCannotProduceSuccessfulReceipt()throws Exception {
        store.record(pending());var wrongKey=new byte[32];Arrays.fill(wrongKey,(byte)1);
        var wrong=new FileDeletionManifest(root,new ObjectCipher("test",Map.of("test",wrongKey)),JsonMapper.builder().build());
        assertThatThrownBy(wrong::entries).isInstanceOf(IllegalStateException.class);
        try(var channel=FileChannel.open(root.resolve(".lock"),StandardOpenOption.WRITE);var lock=channel.lock()){
            assertThat(lock.isValid()).isTrue();assertThatThrownBy(()->store.record(pending())).isInstanceOf(RuntimeException.class);
        }
        assertThat(store.entries()).hasSize(1);
    }
    @Test void validOrphanIsRecoveredIntoCatalogOnRetry()throws Exception {
        store.entries();byte[] emptyCatalog=Files.readAllBytes(root.resolve("catalog-v1"));var e=store.record(pending());
        Files.write(root.resolve("catalog-v1"),emptyCatalog);assertThat(store.entries()).containsExactly(e);store.record(e);
        Files.delete(file(e));assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
    }
    @Test void malformedOrIncompleteManifestRecordsAreRejected()throws Exception {
        var e=pending();
        for(var invalid:List.of(new Entry(null,e.request(),"USER",requested,requested,e.purgeDueAt(),null),new Entry(e.subject(),null,"USER",requested,requested,e.purgeDueAt(),null),new Entry(e.subject(),e.request(),"USER",null,requested,e.purgeDueAt(),null),new Entry(e.subject(),e.request(),"USER",requested,null,e.purgeDueAt(),null),new Entry(e.subject(),e.request(),"USER",requested,requested,null,null),new Entry(e.subject(),e.request(),"INVALID",requested,requested,e.purgeDueAt(),null)))
            assertThatThrownBy(()->store.record(invalid)).isInstanceOf(IllegalArgumentException.class);
        store.record(e);Files.writeString(file(e),"malformed");assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
        Files.writeString(file(e),"x".repeat(8193));assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
    }
    @Test void catalogCannotPointOutsideItsRootOrAcceptOversizedContent()throws Exception {
        store.entries();var cipher=new ObjectCipher("test",Map.of("test",new byte[32]));
        byte[] plain="[\"../outside.entry\"]".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.writeString(root.resolve("catalog-v1"),"test\n"+Base64.getEncoder().encodeToString(cipher.encrypt("test","deletion-catalog-v1",plain)));
        assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
        Files.writeString(root.resolve("catalog-v1"),"x".repeat(2_000_001));assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
    }
    @Test void encryptedRecordIdentityMustMatchItsFilenameAndAllRequiredDates()throws Exception {
        var e=store.record(pending());var cipher=new ObjectCipher("test",Map.of("test",new byte[32]));var mapper=JsonMapper.builder().findAndAddModules().build();
        for(var invalid:List.of(new Entry(UUID.randomUUID(),e.request(),"USER",requested,requested,e.purgeDueAt(),null),new Entry(e.subject(),null,"USER",requested,requested,e.purgeDueAt(),null),new Entry(e.subject(),e.request(),"USER",null,requested,e.purgeDueAt(),null),new Entry(e.subject(),e.request(),"USER",requested,null,e.purgeDueAt(),null),new Entry(e.subject(),e.request(),"USER",requested,requested,null,null))) {
            Files.writeString(file(e),"test\n"+Base64.getEncoder().encodeToString(cipher.encrypt("test","deletion-manifest:"+file(e).getFileName(),mapper.writeValueAsBytes(invalid))));
            assertThatThrownBy(store::entries).isInstanceOf(IllegalStateException.class);
        }
    }
    @Test void abandonedEncryptedFragmentsExpireWithoutRemovingRecentWrites()throws Exception {
        store.entries();Path old=root.resolve(".pending-"+UUID.randomUUID()),recent=root.resolve(".catalog-"+UUID.randomUUID());
        Files.writeString(old,"encrypted-fragment");Files.writeString(recent,"encrypted-fragment");
        Files.setLastModifiedTime(old,java.nio.file.attribute.FileTime.from(requested.minusSeconds(86401)));
        Files.setLastModifiedTime(recent,java.nio.file.attribute.FileTime.from(requested));
        store.expire(requested);assertThat(Files.exists(old)).isFalse();assertThat(Files.exists(recent)).isTrue();assertThat(store.entries()).isEmpty();
    }
    @Test void calendarInactivityAndRetentionBoundariesAreExplicit(){
        assertThat(PrivacyDates.inactiveSince(Instant.parse("2024-02-29T12:00:00Z"))).isEqualTo(Instant.parse("2022-02-28T12:00:00Z"));
        assertThat(PrivacyDates.purgeDue(requested)).isEqualTo(requested.plus(Duration.ofDays(30)));
        assertThat(PrivacyDates.manifestExpired(null,requested)).isFalse();
        assertThat(PrivacyDates.manifestExpired(requested,requested.plus(Duration.ofDays(42)).minusNanos(1))).isFalse();
        assertThat(PrivacyDates.manifestExpired(requested,requested.plus(Duration.ofDays(42)))).isTrue();
    }
}
