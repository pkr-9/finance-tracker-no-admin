package com.tracker.finance;
import com.tracker.finance.modules.reporting.application.*;
import com.tracker.finance.modules.reporting.application.ReportViews.*;
import com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class ReportExtensionsTest {
    @SuppressWarnings("unchecked") final ObjectProvider<ReportContribution> providers=mock(ObjectProvider.class);
    final ReportExtensions extensions=new ReportExtensions(providers);
    final List<ReportContribution> installed=new ArrayList<>();
    @BeforeEach void setup(){when(providers.orderedStream()).thenAnswer(i->installed.stream());TransactionSynchronizationManager.setActualTransactionActive(true);}
    @AfterEach void cleanup(){TransactionSynchronizationManager.clear();}
    ReportContribution.Context context(UUID account){return new ReportContribution.Context(UUID.randomUUID(),new ReportScope(UUID.randomUUID(),"Area","PERSONAL","UTC","INR",LocalDate.of(2024,1,1),LocalDate.of(2024,1,31),account));}
    ReportContribution source(String id,SectionGroup group,int rows){return new ReportContribution(){
        public String id(){return id;}public SectionGroup group(){return group;}
        public Set<Measure> actualMeasures(){return Set.of(Measure.TAX_PAYMENT);}
        public List<ProjectionItem> read(Context c){return Collections.nCopies(rows,new ProjectionItem("Expected only",Money.parse("12.34"),"Not actual cash"));}
    };}
    @Test void missingModulesAreUnavailableNotZero(){
        assertThat(extensions.available(Measure.INCOME)).isTrue();
        assertThat(extensions.available(Measure.TAX_PAYMENT)).isFalse();
        var result=extensions.read(SectionGroup.EXPECTED,context(null));assertThat(result.status()).isEqualTo(Availability.NOT_AVAILABLE);assertThat(result.sources()).isEmpty();
    }
    @Test void futureContributionsStaySeparateAndExplicit(){
        installed.add(source("tax",SectionGroup.EXPECTED,1));assertThat(extensions.available(Measure.TAX_PAYMENT)).isTrue();assertThat(extensions.available(Measure.CAPITAL_COST)).isFalse();
        var result=extensions.read(SectionGroup.EXPECTED,context(null));assertThat(result.status()).isEqualTo(Availability.AVAILABLE);assertThat(result.sources().getFirst().items().getFirst().amount()).isEqualTo(Money.parse("12.34"));
        assertThat(extensions.read(SectionGroup.OUTSTANDING,context(null)).sources()).isEmpty();
    }
    @Test void accountFilterNeverInvokesShareProvider(){
        var provider=mock(ReportContribution.class);installed.add(provider);assertThat(extensions.read(SectionGroup.HOUSEHOLD_SHARES,context(UUID.randomUUID())).status()).isEqualTo(Availability.EXCLUDED_BY_ACCOUNT_FILTER);verifyNoInteractions(provider);
    }
    @Test void oversizedOrDuplicateProvidersFailClosed(){
        installed.add(source("first",SectionGroup.EXPECTED,101));assertThatThrownBy(()->extensions.read(SectionGroup.EXPECTED,context(null))).isInstanceOf(IllegalStateException.class);
        installed.clear();installed.add(source("same",SectionGroup.EXPECTED,1));installed.add(source("same",SectionGroup.EXPECTED,1));assertThatThrownBy(()->extensions.read(SectionGroup.EXPECTED,context(null))).isInstanceOf(IllegalStateException.class);
    }
    @Test void contributionReadsRequireCallerTransaction(){TransactionSynchronizationManager.clear();assertThatThrownBy(()->extensions.read(SectionGroup.EXPECTED,context(null))).isInstanceOf(IllegalStateException.class);}
}
