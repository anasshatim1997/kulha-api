package ma.kulha.merchant.verification;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
@Service
public class DocumentVerificationService {
    private final Path root;
    private final long maxBytes;
    public DocumentVerificationService(@Value("${kulha.documents.storage-path:./private-documents}") String storagePath, @Value("${kulha.documents.max-bytes:10485760}") long maxBytes) {
        this.root = Path.of(storagePath).toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
    }
    public StoredDocument store(UUID merchantId, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("A document is required");
        if (file.getSize() > maxBytes) throw new IllegalArgumentException("Document exceeds maximum size");
        String type = file.getContentType();
        if (type == null || !(type.equals("image/jpeg") || type.equals("image/png") || type.equals("application/pdf"))) throw new IllegalArgumentException("Only JPEG, PNG and PDF files are accepted");
        byte[] bytes = file.getBytes();
        UUID id = UUID.randomUUID();
        Path directory = root.resolve(merchantId.toString()).normalize();
        if (!directory.startsWith(root)) throw new IllegalArgumentException("Invalid storage location");
        Files.createDirectories(directory);
        Path target = directory.resolve(id.toString()).normalize();
        if (!target.startsWith(directory)) throw new IllegalArgumentException("Invalid storage location");
        Files.write(target, bytes);
        return new StoredDocument(id, target.toString(), file.getOriginalFilename() == null ? "document" : file.getOriginalFilename(), type, bytes.length);
    }
    public record StoredDocument(UUID id, String storageKey, String originalFilename, String contentType, long sizeBytes) {}
}