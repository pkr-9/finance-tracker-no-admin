package com.tracker.finance;
import com.tracker.finance.modules.household.domain.HouseholdMath;
import com.tracker.finance.modules.household.domain.HouseholdMath.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class HouseholdMathTest {
    static final UUID A=UUID.fromString("00000000-0000-0000-0000-000000000001"),B=UUID.fromString("80000000-0000-0000-0000-000000000002"),C=UUID.fromString("ffffffff-0000-0000-0000-000000000003");
    static Money m(String x){return Money.parse(x);}
    @Test void equalRemainderUsesCanonicalUuidOrderAcrossSignedBoundary() {
        var split=HouseholdMath.shares(m("1000"),Method.EQUAL,List.of(new Weight(C,null,null),new Weight(B,null,null),new Weight(A,null,null)));
        assertThat(split).containsEntry(A,m("333.34")).containsEntry(B,m("333.33")).containsEntry(C,m("333.33"));
        assertThat(HouseholdMath.shares(m("0.01"),Method.EQUAL,List.of(new Weight(B,null,null),new Weight(A,null,null)))).containsEntry(A,m("0.01")).containsEntry(B,m("0"));
    }
    @Test void exactAndPercentModesRetainExactTotals() {
        assertThat(HouseholdMath.shares(m("1000"),Method.EXACT,List.of(new Weight(A,m("700"),null),new Weight(B,m("300"),null)))).containsEntry(A,m("700"));
        assertThat(HouseholdMath.shares(m("0.03"),Method.PERCENTAGE,List.of(new Weight(A,null,"50.00"),new Weight(B,null,"50")))).containsEntry(A,m("0.02")).containsEntry(B,m("0.01"));
    }
    @Test void memberJointAndDependentObligationsAreSeparateFromConsumption() {
        var shares=List.of(new Share(A,A,m("400")),new Share(B,B,m("400")),new Share(C,C,m("400")));
        assertThat(HouseholdMath.obligations(Map.of(A,m("600")),shares)).containsEntry(A,m("400")).containsEntry(B,m("-200")).containsEntry(C,m("-200"));
        assertThat(HouseholdMath.obligations(Map.of(A,m("700"),B,m("300")),List.of(new Share(A,A,m("500")),new Share(B,B,m("500"))))).containsEntry(A,m("200")).containsEntry(B,m("-200"));
        assertThat(HouseholdMath.obligations(Map.of(A,m("100")),List.of(new Share(C,B,m("100"))))).containsEntry(A,m("100")).containsEntry(B,m("-100"));
        assertThat(HouseholdMath.obligations(Map.of(),shares).values()).allMatch(v->v.equals(m("0")));
    }
    @Test void residualZeroAndHugeInputUseNoFloatingPoint() {
        assertThat(HouseholdMath.obligations(Map.of(A,m("0")),List.of(new Share(A,A,m("0"))))).containsEntry(A,m("0"));
        var result=HouseholdMath.shares(m("999999999.99"),Method.PERCENTAGE,List.of(new Weight(A,null,"33.33"),new Weight(B,null,"33.33"),new Weight(C,null,"33.34")));
        assertThat(result.values().stream().reduce(m("0"),Money::plus)).isEqualTo(m("999999999.99"));
    }
    @Test void invalidSplitShapeAndTotalsAreRejected() {
        for(var rows:List.of(List.<Weight>of(),List.of(new Weight(A,null,null),new Weight(A,null,null))))
            assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,rows)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),null,List.of(new Weight(A,null,null)))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,null)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,Arrays.asList((Weight)null))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,List.of(new Weight(null,null,null)))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,List.of(new Weight(A,m("1"),null)))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,List.of(new Weight(A,null,"100")))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EXACT,List.of(new Weight(A,null,null)))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EXACT,List.of(new Weight(A,m("1"),"100")))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EXACT,List.of(new Weight(A,m("0"),null)))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.PERCENTAGE,List.of(new Weight(A,null,"99.99")))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.PERCENTAGE,List.of(new Weight(A,m("1"),"100")))).isInstanceOf(PlatformException.class);
        for(String percent:Arrays.asList(null,"0","-1","100.01","1e2","00.5","50.001","abc"))
            assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.PERCENTAGE,List.of(new Weight(A,null,percent)))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.shares(m("1"),Method.EQUAL,Collections.nCopies(21,new Weight(A,null,null)))).isInstanceOf(PlatformException.class);
    }
    @Test void invalidResidualAllocationsFail() {
        assertThatThrownBy(()->HouseholdMath.allocate(-1,Map.of(A,1L))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.allocate(1,Map.of())).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.allocate(1,Map.of(A,-1L))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.allocate(1,Map.of(A,0L))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.obligations(Map.of(A,m("2")),List.of(new Share(B,B,m("1"))))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.obligations(Map.of(A,m("-1")),List.of(new Share(B,B,m("1"))))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->HouseholdMath.obligations(Map.of(),List.of(new Share(B,B,m("-1"))))).isInstanceOf(PlatformException.class);
    }
    @Test void generatedAllocationsConserveEveryPaiseAndIgnoreInputOrder() {
        var random=new Random(7721);
        for(int i=0;i<1000;i++) {
            long total=1+random.nextInt(1_000_000),wa=random.nextInt(10000),wb=1+random.nextInt(10000);
            var weights=new LinkedHashMap<UUID,Long>();weights.put(B,wb);weights.put(A,wa);
            var result=HouseholdMath.allocate(total,weights);
            assertThat(result.values().stream().mapToLong(HouseholdMath::paise).sum()).isEqualTo(total);
            assertThat(result).isEqualTo(HouseholdMath.allocate(total,Map.of(A,wa,B,wb)));
            assertThat(result.values()).allMatch(v->v.value().signum()>=0);
        }
    }
}
