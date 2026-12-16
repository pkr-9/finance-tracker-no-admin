package com.tracker.finance;
import com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LedgerRulesTest {
    final UUID w=UUID.randomUUID(),a=UUID.randomUUID(),b=UUID.randomUUID(),category=UUID.randomUUID();
    final LocalDate date=LocalDate.of(2024,2,29);
    Posting p(UUID id,String amount){return new Posting(id,Money.parse(amount));}
    Effect e(String type,String amount){return new Effect(category,type,Money.parse(amount));}
    Draft d(Kind kind,String amount,List<Posting> postings,List<Effect> effects){return new Draft(w,kind,date,"Example",null,Money.parse(amount),postings,effects);}
    void invalid(Draft draft){assertThatThrownBy(()->LedgerRules.validate(draft)).isInstanceOf(PlatformException.class);}
    @Test void explicitEffectAccountMustMatchItsPosting(){
        LedgerRules.validate(d(Kind.INCOME,"1",List.of(p(a,"1")),List.of(new Effect(category,"INCOME",Money.parse("1"),a))));
        invalid(d(Kind.INCOME,"1",List.of(p(a,"1")),List.of(new Effect(category,"INCOME",Money.parse("1"),b))));
    }
    @Test void signedOpeningsAndAdjustmentsNeverCreateIncome(){
        for(Kind kind:List.of(Kind.OPENING,Kind.ADJUSTMENT))for(String value:List.of("0","-0.01","999999999.99","-999999999.99"))LedgerRules.validate(d(kind,value,List.of(p(a,value)),List.of()));
        invalid(d(Kind.OPENING,"1",List.of(p(a,"2")),List.of()));invalid(d(Kind.ADJUSTMENT,"1",List.of(p(a,"1")),List.of(e("INCOME","1"))));
        invalid(d(Kind.OPENING,"1",List.of(p(a,"1"),p(b,"1")),List.of()));
    }
    @Test void incomeAndExpenseRequireMatchingDirectionAndCategoryEffect(){
        for(int i=1;i<=200;i++){
            String amount=new java.math.BigDecimal(i).movePointLeft(2).toPlainString();
            LedgerRules.validate(d(Kind.INCOME,amount,List.of(p(a,amount)),List.of(e("INCOME",amount))));
            LedgerRules.validate(d(Kind.EXPENSE,amount,List.of(p(a,"-"+amount)),List.of(e("CONSUMPTION",amount))));
        }
        invalid(d(Kind.EXPENSE,"1",List.of(p(a,"1")),List.of(e("CONSUMPTION","1"))));
        invalid(d(Kind.INCOME,"1",List.of(p(a,"1")),List.of()));
        invalid(d(Kind.INCOME,"1",List.of(p(a,"1"),p(b,"1")),List.of(e("INCOME","1"))));
        invalid(d(Kind.EXPENSE,"1",List.of(p(a,"-1")),List.of(e("INCOME","1"))));
        invalid(d(Kind.INCOME,"1",List.of(p(a,"1")),List.of(e("INCOME","2"))));
        invalid(d(Kind.INCOME,"1",List.of(p(a,"1")),List.of(new Effect(null,"INCOME",Money.parse("1")))));
    }
    @Test void cardRepaymentTransfersExactlyAndHasNoSpendingEffect(){
        LedgerRules.validate(d(Kind.TRANSFER,"25.03",List.of(p(a,"-25.03"),p(b,"25.03")),List.of()));
        invalid(d(Kind.TRANSFER,"1",List.of(p(a,"-1")),List.of()));
        invalid(d(Kind.TRANSFER,"1",List.of(p(a,"-1"),p(b,"1")),List.of(e("CONSUMPTION","1"))));
        invalid(d(Kind.TRANSFER,"1",List.of(p(a,"-1"),p(b,"2")),List.of()));
        invalid(d(Kind.TRANSFER,"1",List.of(p(a,"-2"),p(b,"2")),List.of()));
        invalid(d(Kind.TRANSFER,"1",List.of(p(a,"-1"),p(a,"1")),List.of()));
    }
    @Test void crossAreaLegsRequireCompleteBalancedPrivateGroup(){
        Draft debit=d(Kind.TRANSFER_LEG,"1",List.of(p(a,"-1")),List.of());
        Draft credit=new Draft(UUID.randomUUID(),Kind.TRANSFER_LEG,date,"Other area",null,Money.parse("1"),List.of(p(b,"1")),List.of());
        LedgerRules.group(List.of(debit,credit));
        assertThatThrownBy(()->LedgerRules.group(List.of(debit))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->LedgerRules.group(List.of())).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->LedgerRules.group(List.of(debit,credit,credit))).isInstanceOf(PlatformException.class);
        for(Draft invalidCredit:List.of(new Draft(w,credit.kind(),date,"X",null,credit.amount(),credit.postings(),List.of()),
            new Draft(credit.workspaceId(),credit.kind(),date.plusDays(1),"X",null,credit.amount(),credit.postings(),List.of()),
            new Draft(credit.workspaceId(),credit.kind(),date,"X",null,Money.parse("2"),List.of(p(b,"2")),List.of()),
            new Draft(credit.workspaceId(),credit.kind(),date,"X",null,credit.amount(),List.of(p(b,"-1")),List.of()),
            d(Kind.OPENING,"1",List.of(p(b,"1")),List.of())))
            assertThatThrownBy(()->LedgerRules.group(List.of(debit,invalidCredit))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->LedgerRules.group(List.of(d(Kind.OPENING,"1",List.of(p(a,"1")),List.of()),credit))).isInstanceOf(PlatformException.class);
        invalid(d(Kind.TRANSFER_LEG,"1",List.of(p(a,"2")),List.of()));
        invalid(d(Kind.TRANSFER_LEG,"1",List.of(p(a,"1")),List.of(e("INCOME","1"))));
        invalid(d(Kind.TRANSFER_LEG,"1",List.of(p(a,"-1"),p(b,"1")),List.of()));
    }
    @Test void malformedDraftsAreRejectedBeforePersistence(){
        invalid(d(Kind.INCOME,"0",List.of(p(a,"0")),List.of(e("INCOME","0"))));
        invalid(d(Kind.INCOME,"-1",List.of(p(a,"-1")),List.of(e("INCOME","-1"))));
        invalid(d(Kind.OPENING,"1",List.of(),List.of()));
        invalid(d(Kind.OPENING,"1",List.of(p(a,"1"),p(b,"1"),p(UUID.randomUUID(),"1")),List.of()));
        invalid(d(Kind.INCOME,"1",List.of(p(a,"1")),List.of(e("INCOME","1"),e("INCOME","1"))));
        var valid=d(Kind.OPENING,"0",List.of(p(a,"0")),List.of());
        invalid(new Draft(w,null,date,"X",null,valid.amount(),valid.postings(),List.of()));
        invalid(new Draft(w,Kind.OPENING,null,"X",null,valid.amount(),valid.postings(),List.of()));
        invalid(new Draft(w,Kind.OPENING,date,"X",null,null,valid.postings(),List.of()));
        for(String title:Arrays.asList(null," ","x".repeat(201)))invalid(new Draft(w,Kind.OPENING,date,title,null,valid.amount(),valid.postings(),List.of()));
        invalid(new Draft(w,Kind.OPENING,date,"X","x".repeat(2001),valid.amount(),valid.postings(),List.of()));
        LedgerRules.validate(new Draft(w,Kind.OPENING,date,"X","Allowed notes",valid.amount(),valid.postings(),List.of()));
        assertThatThrownBy(()->LedgerRules.name(null)).isInstanceOf(PlatformException.class);
        for(String value:List.of(" ","x".repeat(101),"cash\ncard"))assertThatThrownBy(()->LedgerRules.name(value)).isInstanceOf(PlatformException.class);
        assertThat(LedgerRules.normalized(" BANK ")).isEqualTo("bank");
        for(String value:Arrays.asList(null," ","x".repeat(501)))assertThatThrownBy(()->LedgerRules.reason(value)).isInstanceOf(PlatformException.class);
        assertThat(LedgerRules.reason(" Correction ")).isEqualTo("Correction");
    }
}
