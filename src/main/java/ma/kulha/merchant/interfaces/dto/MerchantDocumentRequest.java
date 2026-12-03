package ma.kulha.merchant.interfaces.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record MerchantDocumentRequest(
        @NotBlank @Size(max = 120) String title,
        @Size(max = 1000) String instructions,
        boolean required,
        Instant dueAt) {
}
