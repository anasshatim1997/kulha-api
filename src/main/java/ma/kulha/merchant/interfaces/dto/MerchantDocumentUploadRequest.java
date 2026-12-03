package ma.kulha.merchant.interfaces.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MerchantDocumentUploadRequest(
        @NotBlank @Size(max = 180) String fileName,
        @NotBlank @Size(max = 80) String contentType,
        @NotBlank @Size(max = 14_000_000) String contentBase64) {
}
