package com.tracker.finance.modules.support.application;
import jakarta.validation.constraints.*;
import java.util.UUID;
public final class SupportViews {
    private SupportViews(){}
    public enum Category { ACCOUNT, IMPORT, EXPORT, BUG, PRIVACY, FEEDBACK, OTHER }
    @io.swagger.v3.oas.annotations.media.Schema(name="SupportRequest")
    public record Create(@NotNull Category category,@NotBlank @Size(max=2000) String message,@Email @Size(max=254) String contactEmail,UUID requestId) {}
    @io.swagger.v3.oas.annotations.media.Schema(name="SupportReceipt")
    public record Receipt(UUID id,String message) {}
}
