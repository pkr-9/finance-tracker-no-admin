package com.tracker.finance;

import com.tracker.finance.modules.privacy.application.*;
import com.tracker.finance.modules.platform.application.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PrivacyRecoveryTest {
    final Instant now=Instant.parse("2026-12-03T00:00:00Z");
    final PrivacyStore store=mock(PrivacyStore.class);
    final DeletionManifest manifest=mock(DeletionManifest.class);
    final PrivateObjectStore objects=mock(PrivateObjectStore.class);
    final RetentionContributor contributor=mock(RetentionContributor.class);
    final SimpleMeterRegistry metrics=new SimpleMeterRegistry();
    final MockEnvironment env=new MockEnvironment().withProperty("app.privacy.enabled","true").withProperty("app.jobs.enabled","true");
    final PrivacyFence fence=new PrivacyFence(env);
    @SuppressWarnings("unchecked") PrivacyWorker worker(){ObjectProvider<PrivateObjectStore> provider=mock(ObjectProvider.class);when(provider.getIfAvailable()).thenReturn(objects);return new PrivacyWorker(store,manifest,fence,Clock.fixed(now,ZoneOffset.UTC),metrics,List.of(contributor),provider,env);}
    DeletionManifest.Entry entry(String kind,Instant read){return new DeletionManifest.Entry(UUID.randomUUID(),UUID.randomUUID(),kind,now.minusSeconds(1),read,now.plus(Duration.ofDays(30)),null);}
    @Test void inaccessibleManifestKeepsApiAndJobsClosedWithoutReadingRestoredPersonalData(){
        when(manifest.entries()).thenThrow(new IllegalStateException("missing store"));var worker=worker();
        assertThatThrownBy(worker::reconcile).hasMessageContaining("service remains closed");assertThat(fence.ready()).isFalse();verifyNoInteractions(store,contributor,objects);worker.tick();verify(store,never()).lifecycle();
    }
    @Test void failedAccessReconciliationBlocksRequestsAndJobsUntilRetry(){
        var worker=worker();
        doThrow(new IllegalStateException("transaction failed")).doNothing().when(store).reconcileAccessEpoch();
        assertThatThrownBy(worker::reconcile).hasMessageContaining("service remains closed");
        assertThat(fence.ready()).isFalse();
        worker.tick();
        verify(store,never()).lifecycle();
        worker.reconcile();
        verify(store,times(2)).reconcileAccessEpoch();
        assertThat(fence.ready()).isTrue();
    }
    @Test void recoverySuppressesEverySubjectBeforePurgeAndPreservesUnexpiredClosureReads(){
        var user=entry("USER",now);var area=entry("WORKSPACE",now.plusSeconds(30));when(manifest.entries()).thenReturn(List.of(user,area));when(manifest.record(any())).thenAnswer(i->i.getArgument(0));when(store.purge(user,100)).thenReturn(false,true);when(contributor.expireBefore(now,100)).thenReturn(1,0);when(objects.expire(100)).thenReturn(1,0);
        worker().reconcile();var order=inOrder(store,manifest);order.verify(manifest).entries();order.verify(store).reconcileAccessEpoch();order.verify(store).suppress(user);order.verify(store).suppress(area);order.verify(manifest).record(user);order.verify(store).purge(user,100);
        verify(store,never()).purge(eq(area),anyInt());verify(store).completed(argThat(e->now.equals(e.completedAt())));verify(store).securityCleanup(100);verify(manifest).expire(now);assertThat(fence.ready()).isTrue();
    }
    @Test void manifestCompletionFailureNeverCreatesACompletedReceiptAndSchedulerPersistsRetry(){
        var e=entry("USER",now);when(manifest.record(any())).thenAnswer(i->{DeletionManifest.Entry value=i.getArgument(0);if(value.completedAt()!=null)throw new IllegalStateException("write failure");return value;});when(store.purge(e,100)).thenReturn(true);when(store.pending(20)).thenReturn(List.of(e));fence.open();var worker=worker();
        for(int i=0;i<7;i++)worker.tick();verify(store,times(7)).failed(e);verify(store,never()).completed(any());assertThat(metrics.counter("privacy.purge.failures").count()).isEqualTo(7);assertThat(fence.ready()).isTrue();
    }
    @Test void maintenanceFailureIsObservableAndDisabledJobsDoNotRun(){
        var worker=worker();env.withProperty("app.jobs.enabled","false");fence.open();worker.tick();verifyNoInteractions(store);env.withProperty("app.jobs.enabled","true");doThrow(new IllegalStateException()).when(store).lifecycle();worker.tick();assertThat(metrics.counter("privacy.maintenance.failures").count()).isEqualTo(1);
    }
    @Test void successfulPurgeRecordsVerifiedCompletionBeforePublishingIt(){
        var e=entry("USER",now);when(manifest.record(any())).thenAnswer(i->i.getArgument(0));when(store.purge(e,100)).thenReturn(true);
        assertThat(worker().advance(e)).isTrue();var order=inOrder(manifest,store);order.verify(manifest).record(e);order.verify(store).purge(e,100);order.verify(manifest).record(argThat(v->now.equals(v.completedAt())));order.verify(store).completed(argThat(v->now.equals(v.completedAt())));
    }
}
