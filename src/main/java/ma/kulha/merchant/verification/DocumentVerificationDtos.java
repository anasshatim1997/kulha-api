package ma.kulha.merchant.verification;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
public final class DocumentVerificationDtos {
    private DocumentVerificationDtos() {}
    public record RequestDocumentRequest(@NotBlank @Size(max = 80) String documentType, @NotBlank @Size(max = 2000) String description, Instant dueAt) {}
    public record DocumentRequestView(UUID id, UUID merchantId, String documentType, String description, Instant dueAt, String status, Instant createdAt) {}
    public record DocumentView(UUID id, UUID requestId, UUID merchantId, String originalFilename, String contentType, long sizeBytes, String status, String ocrStatus, Object ocrPayload, Instant createdAt) {}
    public record ReviewDocumentRequest(@NotBlank String decision, @Size(max = 2000) String reason) {}
    public record DocumentContent(byte[] content, String contentType, String filename) {}
}