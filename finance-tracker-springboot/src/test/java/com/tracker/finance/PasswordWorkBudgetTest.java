package com.tracker.finance;
import com.tracker.finance.modules.identity.infrastructure.PasswordWorkBudget;
import com.tracker.finance.shared.errors.PlatformException;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class PasswordWorkBudgetTest {
    @Test void burstsFailFastAndSlotsRecoverAfterSuccessOrFailure()throws Exception {
        var budget=new PasswordWorkBudget();var started=new CountDownLatch(2);var finish=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Integer> work=()->budget.perform(()->{started.countDown();try{finish.await(5,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}return 1;});
            var first=pool.submit(work);var second=pool.submit(work);
            try {assertThat(started.await(5,TimeUnit.SECONDS)).isTrue();assertThatThrownBy(()->budget.perform(()->3)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("AUTHENTICATION_BUSY"));}
            finally {finish.countDown();}
            assertThat(first.get()+second.get()).isEqualTo(2);
        }
        assertThatThrownBy(()->budget.perform(()->{throw new IllegalStateException("synthetic");})).isInstanceOf(IllegalStateException.class);
        assertThat(budget.perform(()->4)).isEqualTo(4);
    }
}
