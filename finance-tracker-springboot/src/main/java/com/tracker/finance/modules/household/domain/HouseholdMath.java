package com.tracker.finance.modules.household.domain;

import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;

/** Exact paise allocation. UUID text order is the stable, documented remainder tie-break. */
public final class HouseholdMath {
    private HouseholdMath() {}
    public enum Method { EQUAL, EXACT, PERCENTAGE }
    public record Weight(UUID participantId, Money amount, String percent) {}
    public record Share(UUID participantId, UUID responsibleAdultId, Money amount) {}
    private static final Comparator<UUID> ORDER = Comparator.comparing(UUID::toString);
    public static Money zero() { return Money.parse("0"); }
    public static long paise(Money value) { return value.value().movePointRight(2).longValueExact(); }
    public static Money money(long paise) { return new Money(BigDecimal.valueOf(paise, 2)); }

    public static Map<UUID, Money> shares(Money total, Method method, List<Weight> rows) {
        total.input(false, false);
        if (method == null || rows == null || rows.isEmpty() || rows.size() > 20)
            throw PlatformException.invalid("INVALID_SPLIT");
        var weights = new TreeMap<UUID, Long>(ORDER);
        for (var row : rows) {
            if (row == null || row.participantId() == null || weights.containsKey(row.participantId()))
                throw PlatformException.invalid("DUPLICATE_BENEFICIARY");
            long weight;
            switch (method) {
                case EQUAL -> {
                    if (row.amount() != null || row.percent() != null) throw PlatformException.invalid("INVALID_SPLIT");
                    weight = 1;
                }
                case EXACT -> {
                    if (row.amount() == null || row.percent() != null) throw PlatformException.invalid("INVALID_SPLIT");
                    weight = paise(row.amount().input(true, false));
                }
                case PERCENTAGE -> {
                    if (row.amount() != null || row.percent() == null || !row.percent().matches("(0|[1-9][0-9]{0,2})(\\.[0-9]{1,2})?"))
                        throw PlatformException.invalid("INVALID_PERCENTAGE");
                    weight = new BigDecimal(row.percent()).movePointRight(2).longValueExact();
                    if (weight <= 0 || weight > 10000) throw PlatformException.invalid("INVALID_PERCENTAGE");
                }
                default -> throw PlatformException.invalid("INVALID_SPLIT");
            }
            weights.put(row.participantId(), weight);
        }
        long sum = weights.values().stream().mapToLong(Long::longValue).sum();
        if (method == Method.EXACT && sum != paise(total) || method == Method.PERCENTAGE && sum != 10000)
            throw PlatformException.invalid("SPLIT_TOTAL_MISMATCH");
        return allocate(paise(total), weights);
    }

    public static Map<UUID, Money> allocate(long total, Map<UUID, Long> weights) {
        if (total < 0 || weights.isEmpty() || weights.values().stream().anyMatch(v -> v < 0))
            throw PlatformException.invalid("INVALID_ALLOCATION");
        long denominator = weights.values().stream().mapToLong(Long::longValue).sum();
        var values = new TreeMap<UUID, Long>(ORDER);
        var remainders = new HashMap<UUID, BigInteger>();
        long assigned = 0;
        for (var entry : weights.entrySet()) {
            var division = denominator == 0 ? new BigInteger[]{BigInteger.ZERO, BigInteger.ZERO}
                : BigInteger.valueOf(total).multiply(BigInteger.valueOf(entry.getValue())).divideAndRemainder(BigInteger.valueOf(denominator));
            long amount = division[0].longValueExact();
            values.put(entry.getKey(), amount); remainders.put(entry.getKey(), division[1]); assigned += amount;
        }
        if (denominator == 0 && total != 0) throw PlatformException.invalid("INVALID_ALLOCATION");
        var order = weights.keySet().stream().sorted(Comparator.<UUID, BigInteger>comparing(remainders::get).reversed().thenComparing(ORDER)).toList();
        for (int i = 0; i < total - assigned; i++) values.merge(order.get(i), 1L, Long::sum);
        var result = new LinkedHashMap<UUID, Money>(); values.forEach((id, value) -> result.put(id, money(value)));
        return Collections.unmodifiableMap(result);
    }

    /** Reused for residual purchase obligations after refunds; zero remainder is valid. */
    public static Map<UUID, Money> obligations(Map<UUID, Money> adultPayments, List<Share> shares) {
        if(adultPayments.values().stream().anyMatch(v->v.value().signum()<0)||shares.stream().anyMatch(s->s.amount().value().signum()<0))
            throw PlatformException.invalid("INVALID_ALLOCATION");
        long personal = adultPayments.values().stream().mapToLong(HouseholdMath::paise).sum();
        var weights = new TreeMap<UUID, Long>(ORDER);
        for (var share : shares) weights.put(share.participantId(), paise(share.amount()));
        long consumption = weights.values().stream().mapToLong(Long::longValue).sum();
        if (personal > consumption || personal < 0) throw PlatformException.invalid("PAYER_TOTAL_MISMATCH");
        var assigned = allocate(personal, weights);
        var result = new TreeMap<UUID, Money>(ORDER);
        adultPayments.forEach((id, value) -> result.merge(id, value, Money::plus));
        for (var share : shares) result.merge(share.responsibleAdultId(), assigned.get(share.participantId()).negate(), Money::plus);
        return Collections.unmodifiableMap(result);
    }
}
