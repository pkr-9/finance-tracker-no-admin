package com.tracker.finance;

import com.tracker.finance.modules.dataexchange.domain.CandidateIndex;
import com.tracker.finance.modules.dataexchange.domain.CandidateIndex.Entry;
import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class CandidateIndexTest {
    private final UUID account=new UUID(0,1),other=new UUID(0,2);
    private final LocalDate date=LocalDate.of(2024,2,10);
    private Entry entry(long id,int offset,String amount,UUID owner,String title){
        return new Entry(new UUID(0,id),1,"EXPENSE",date.plusDays(offset),Money.parse(amount),owner,title);
    }
    @Test void matchesExactSignedMoneyDatesAndAccountPerspective(){
        var same=entry(1,0,"-10",account,"Different title");
        var nearby=entry(2,3,"-10",account,"GROCERIES");
        var transfer=entry(3,-3,"10",other,"Any title");
        var index=new CandidateIndex(account,List.of(same,nearby,transfer,
            entry(4,1,"-10",account,"Other purchase"),entry(5,4,"-10",account,"Groceries"),
            entry(6,0,"10",account,"Groceries"),entry(7,0,"-10.01",account,"Groceries")));
        assertThat(index.matches(date,Money.parse("-10.00"),"Groceries")).containsExactly(nearby,same,transfer);
        assertThat(index.matches(date,Money.parse("10"),"Groceries")).containsExactly(entry(6,0,"10",account,"Groceries"));
        assertThat(index.matches(date,Money.parse("-20"),"Groceries")).isEmpty();
    }
    @Test void mergesNearbyOwnAndOtherAccountCandidatesInStableOrder(){
        var own1=entry(1,1,"-10",account,"Groceries");var other2=entry(2,1,"10",other,"Transfer");
        var own3=entry(3,1,"-10",account,"Groceries");var other4=entry(4,1,"10",other,"Transfer");
        var index=new CandidateIndex(account,List.of(other4,own3,other2,own1));
        assertThat(index.matches(date,Money.parse("-10"),"groceries")).containsExactly(own1,other2,own3,other4);
        assertThat(index.matches(date,Money.parse("-10"),"No title match")).containsExactly(other2,other4);
    }
    @Test void capsDenseDuplicateBucketsWithoutDiscardingMatchingRules(){
        var entries=new ArrayList<Entry>();for(int i=20;i>=1;i--)entries.add(entry(i,0,"-10",account,"Repeated"));
        var exact=new CandidateIndex(account,entries).matches(date,Money.parse("-10"),"Any title");
        assertThat(exact).hasSize(10);assertThat(exact.getFirst().eventId()).isEqualTo(new UUID(0,1));assertThat(exact.getLast().eventId()).isEqualTo(new UUID(0,10));
        var nearby=new CandidateIndex(account,entries).matches(date.minusDays(1),Money.parse("-10"),"Repeated");
        assertThat(nearby).containsExactlyElementsOf(exact);
        assertThat(new CandidateIndex(account,List.of()).matches(date,Money.parse("1"),"None")).isEmpty();
    }
    @Test void usesUnsignedUuidOrderingAndRetainsDistinctAccountPostings(){
        var high=new Entry(new UUID(Long.MIN_VALUE,0),1,"TRANSFER",date,Money.parse("10"),other,"Transfer");
        var low=entry(1,0,"-10",account,"Transfer");
        var secondPosting=new Entry(low.eventId(),1,"TRANSFER",date,Money.parse("10"),other,"Transfer");
        assertThat(new CandidateIndex(account,List.of(high,secondPosting,low)).matches(date,Money.parse("-10"),"Transfer")).containsExactly(low,secondPosting,high);
    }
}
