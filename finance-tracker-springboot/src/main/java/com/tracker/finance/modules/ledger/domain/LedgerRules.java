package com.tracker.finance.modules.ledger.domain;

import com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.util.*;

public final class LedgerRules {
    private LedgerRules() {}
    public static String name(String value) {
        if(value==null)throw PlatformException.invalid("INVALID_NAME");
        String clean=value.strip();
        if(clean.isEmpty()||clean.length()>100||clean.codePoints().anyMatch(Character::isISOControl))throw PlatformException.invalid("INVALID_NAME");
        return clean;
    }
    public static String normalized(String value){return name(value).toLowerCase(Locale.ROOT);}
    public static String reason(String value){
        if(value==null||value.isBlank()||value.length()>500)throw PlatformException.invalid("REASON_REQUIRED");return value.strip();
    }
    public static void validate(Draft draft) {
        if(draft.kind()==null||draft.date()==null||draft.amount()==null||draft.title()==null||draft.title().isBlank()||draft.title().length()>200||draft.notes()!=null&&draft.notes().length()>2000)
            throw PlatformException.invalid("INVALID_LEDGER_DRAFT");
        if(draft.kind()!=Kind.ADJUSTMENT)draft.amount().input(draft.kind()==Kind.OPENING || draft.kind()==Kind.WITHHOLDING_ONLY,true);
        boolean shared = Set.of(Kind.HOUSEHOLD_EXPENSE,Kind.HOUSEHOLD_REFUND).contains(draft.kind());
        boolean settlement = draft.kind()==Kind.SETTLEMENT || draft.kind()==Kind.SETTLEMENT_REVERSAL;
        if((!shared&&!settlement&&draft.kind()!=Kind.WITHHOLDING_ONLY&&draft.postings().isEmpty())||draft.postings().size()>(shared?20:2)||draft.effects().size()>1)throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
        if(draft.postings().stream().map(Posting::accountId).distinct().count()!=draft.postings().size())throw PlatformException.invalid("DUPLICATE_ACCOUNT");
        if(draft.kind()!=Kind.ADJUSTMENT)for(var p:draft.postings())p.amount().input(draft.kind()==Kind.OPENING,true);
        Money amount=draft.amount(),zero=Money.parse("0");
        for(var effect:draft.effects())if(effect.accountId()!=null&&draft.postings().stream().noneMatch(p->p.accountId().equals(effect.accountId())))throw PlatformException.invalid("INVALID_EFFECT_ACCOUNT");
        switch(draft.kind()) {
            case OPENING,ADJUSTMENT -> {
                if(draft.postings().size()!=1||!draft.postings().getFirst().amount().equals(amount)||!draft.effects().isEmpty())throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case INCOME,RECEIPT,EXPENSE,REFUND -> {
                amount.input(false,false);
                String type=draft.kind()==Kind.INCOME || draft.kind()==Kind.RECEIPT?"INCOME":"CONSUMPTION";
                Money signed=draft.kind()==Kind.EXPENSE?amount.negate():amount;
                if(draft.postings().size()!=1||!draft.postings().getFirst().amount().equals(signed)||draft.effects().size()!=1)
                    throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
                var effect=draft.effects().getFirst();
                Money reportAmount=draft.kind()==Kind.REFUND?amount.negate():amount;
                if(effect.categoryId()==null||!(type.equals(effect.type())||draft.kind()==Kind.EXPENSE&&"TAX_PAYMENT".equals(effect.type()))||!reportAmount.equals(effect.amount()))throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case TRANSFER,ALLOWANCE_TRANSFER -> {
                amount.input(false,false);
                if(draft.postings().size()!=2||!draft.effects().isEmpty()||!draft.postings().get(0).amount().plus(draft.postings().get(1).amount()).equals(zero)
                    ||!draft.postings().stream().allMatch(p->p.amount().value().abs().equals(amount.value())))throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case TRANSFER_LEG -> {
                amount.input(false,false);
                if(draft.postings().size()!=1||!draft.effects().isEmpty()||!draft.postings().getFirst().amount().value().abs().equals(amount.value()))throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case HOUSEHOLD_EXPENSE,HOUSEHOLD_REFUND -> {
                amount.input(false,false);
                boolean refund=draft.kind()==Kind.HOUSEHOLD_REFUND;
                Money moved=zero;
                for(var posting:draft.postings()) {
                    if(posting.amount().value().signum()!=(refund?1:-1))throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
                    moved=moved.plus(refund?posting.amount():posting.amount().negate());
                }
                if(moved.value().compareTo(amount.value())>0||draft.effects().size()!=1)throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
                var effect=draft.effects().getFirst();
                if(effect.categoryId()==null||effect.accountId()!=null||!"CONSUMPTION".equals(effect.type())||!effect.amount().equals(refund?amount.negate():amount))
                    throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case WITHHOLDING_ONLY -> {
                if(amount.value().signum()!=0 || !draft.postings().isEmpty() || !draft.effects().isEmpty())
                    throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case SETTLEMENT, SETTLEMENT_REVERSAL -> {
                amount.input(false,false);
                if(!draft.postings().isEmpty() || !draft.effects().isEmpty())throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
            case CONTRIBUTION,FUNDING_OUT,FUNDING_IN -> {
                amount.input(false,false);
                if(draft.postings().size()!=1||!draft.effects().isEmpty()||!draft.postings().getFirst().amount().equals(draft.kind()==Kind.FUNDING_OUT?amount.negate():amount))
                    throw PlatformException.invalid("INVALID_LEDGER_SHAPE");
            }
        }
    }
    public static void group(List<Draft> drafts) {
        if(drafts.isEmpty()||drafts.size()>2)throw PlatformException.invalid("INVALID_LEDGER_GROUP");
        drafts.forEach(LedgerRules::validate);
        if(drafts.size()==1) {
            if(drafts.getFirst().kind()==Kind.TRANSFER_LEG)throw PlatformException.invalid("TRANSFER_PAIR_REQUIRED");return;
        }
        var a=drafts.get(0);var b=drafts.get(1);
        if(a.kind()!=Kind.TRANSFER_LEG||b.kind()!=Kind.TRANSFER_LEG||a.workspaceId().equals(b.workspaceId())||!a.date().equals(b.date())||!a.amount().equals(b.amount())
            ||!a.postings().getFirst().amount().plus(b.postings().getFirst().amount()).equals(Money.parse("0")))throw PlatformException.invalid("INVALID_LEDGER_GROUP");
    }
}
