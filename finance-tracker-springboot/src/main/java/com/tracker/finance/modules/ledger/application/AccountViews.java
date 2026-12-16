package com.tracker.finance.modules.ledger.application;
import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
public final class AccountViews {
    private AccountViews() {}
    public enum AccountType { CASH,BANK,WALLET,CREDIT_CARD }
    public enum CategoryType { INCOME,EXPENSE }
    public record CreateAccount(@NotBlank @Size(max=100) String name,@NotNull AccountType type,
        @NotNull @Schema(type="string",example="-1200.50") Money openingBalance,@NotBlank String openingDate) {}
    public record UpdateAccount(@Size(min=1,max=100) String name,Boolean archived) {}
    public record CorrectOpening(@NotBlank String openingDate,@NotNull @Schema(type="string") Money openingBalance,@NotBlank @Size(max=500) String reason) {}
    public record OpeningRevision(UUID id,long version,LocalDate date,@Schema(type="string") Money amount,String reason,Instant recordedAt) {}
    @Schema(name="FinancialAccount")
    public record Account(UUID id,String name,AccountType type,String currency,boolean archived,
        @Schema(type="string") Money position,@Schema(type="string") Money owedAmount,LocalDate asOf,long version,
        LocalDate openingDate,@Schema(type="string") Money openingBalance,UUID openingEventId,List<OpeningRevision> openingHistory,boolean moreOpeningHistory,boolean legacyReconstructed) {}
    public record OpeningCorrection(Account account,LedgerWriter.Written openingEvent) {}
    public record CreateCategory(@NotBlank @Size(max=100) String name,@NotNull CategoryType applicableTo) {}
    public record UpdateCategory(@Size(min=1,max=100) String name,Boolean archived) {}
    public record Category(UUID id,String name,CategoryType applicableTo,boolean archived,boolean defaultCategory,long version) {}
}
