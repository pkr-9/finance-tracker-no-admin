package com.tracker.finance.modules.dataexchange.domain;

import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import java.util.*;

/** Bounded preview snapshot. Matching does not query or modify financial records. */
public final class CandidateIndex {
    public record Entry(UUID eventId,long version,String type,LocalDate date,Money amount,UUID accountId,String title) {}
    private record Key(LocalDate date,Money signedAmount) {}
    private static final Comparator<Entry> ORDER=Comparator.comparing(Entry::eventId,CandidateIndex::compareUuid)
        .thenComparing(Entry::accountId,CandidateIndex::compareUuid);
    private static final class Bucket {
        final List<Entry> all=new ArrayList<>(),otherAccounts=new ArrayList<>();
        final Map<String,List<Entry>> ownTitles=new HashMap<>();
    }
    private final Map<Key,Bucket> buckets=new HashMap<>();
    private static int compareUuid(UUID left,UUID right){
        int high=Long.compareUnsigned(left.getMostSignificantBits(),right.getMostSignificantBits());
        return high==0?Long.compareUnsigned(left.getLeastSignificantBits(),right.getLeastSignificantBits()):high;
    }
    public CandidateIndex(UUID account,List<Entry> entries){
        for(var entry:entries.stream().sorted(ORDER).toList()){
            boolean own=account.equals(entry.accountId());
            var bucket=buckets.computeIfAbsent(new Key(entry.date(),own?entry.amount():entry.amount().negate()),key->new Bucket());
            bucket.all.add(entry);
            if(own)bucket.ownTitles.computeIfAbsent(entry.title().toLowerCase(Locale.ROOT),key->new ArrayList<>()).add(entry);
            else bucket.otherAccounts.add(entry);
        }
    }
    public List<Entry> matches(LocalDate date,Money signedAmount,String title){
        var result=new ArrayList<Entry>();
        for(int offset=3;offset>=-3&&result.size()<10;offset--){
            var bucket=buckets.get(new Key(date.plusDays(offset),signedAmount));if(bucket==null)continue;
            if(offset==0){for(var entry:bucket.all){result.add(entry);if(result.size()==10)break;}}
            else merge(result,bucket.otherAccounts,bucket.ownTitles.getOrDefault(title.toLowerCase(Locale.ROOT),List.of()));
        }
        return List.copyOf(result);
    }
    private static void merge(List<Entry> result,List<Entry> other,List<Entry> own){
        int a=0,b=0;
        while(result.size()<10&&(a<other.size()||b<own.size())){
            if(b==own.size()||(a<other.size()&&ORDER.compare(other.get(a),own.get(b))<=0))result.add(other.get(a++));
            else result.add(own.get(b++));
        }
    }
}
