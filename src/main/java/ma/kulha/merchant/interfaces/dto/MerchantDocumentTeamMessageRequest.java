package ma.kulha.merchant.interfaces.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MerchantDocumentTeamMessageRequest(
        @NotBlank @Size(max = 2000) String message) {
}
