package ma.kulha.merchant.interfaces.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record MerchantDocumentReviewRequest(
        @NotNull Action action,
        @Size(max = 1000) String note,
        Instant dueAt) {
    public enum Action {
        ACCEPT,
        REQUEST_REUPLOAD
    }
}
