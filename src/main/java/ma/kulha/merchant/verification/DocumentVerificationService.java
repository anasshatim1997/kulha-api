package ma.kulha.merchant.verification;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentVerificationService {
    private static final byte[] PNG_SIGNATURE = new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
    private final Path root;
    private final long maxBytes;

    public DocumentVerificationService(
            @Value("${kulha.documents.storage-path:./private-documents}") String storagePath,
            @Value("${kulha.documents.max-bytes:10485760}") long maxBytes) {
        this.root = Path.of(storagePath).toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
    }

    public StoredDocument store(UUID merchantId, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("A document is required");
        if (file.getSize() > maxBytes) throw new IllegalArgumentException("Document exceeds maximum size");
        byte[] bytes = file.getBytes();
        String type = detectContentType(bytes);
        if (type == null) throw new IllegalArgumentException("Only valid JPEG, PNG and PDF files are accepted");
        String suppliedName = file.getOriginalFilename() == null ? "document" : file.getOriginalFilename();
        String filename = Path.of(suppliedName.replace((char) 92, '/')).getFileName().toString()
                .replaceAll("[\\\\p{Cntrl}]", "");
        if (filename.isBlank()) filename = "document";
        if (filename.length() > 255) filename = filename.substring(filename.length() - 255);
        UUID id = UUID.randomUUID();
        Path directory = root.resolve(merchantId.toString()).normalize();
        if (!directory.startsWith(root)) throw new IllegalArgumentException("Invalid storage location");
        Files.createDirectories(directory);
        restrictPermissions(directory, true);
        Path target = directory.resolve(id.toString()).normalize();
        if (!target.startsWith(directory)) throw new IllegalArgumentException("Invalid storage location");
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        restrictPermissions(target, false);
        return new StoredDocument(id, target.toString(), filename, type, bytes.length);
    }

    public byte[] read(String storageKey) throws IOException {
        Path path = Path.of(storageKey).toAbsolutePath().normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path)) throw new IllegalArgumentException("Document not found");
        return Files.readAllBytes(path);
    }

    private String detectContentType(byte[] bytes) {
        if (bytes.length >= 8 && startsWith(bytes, PNG_SIGNATURE)) return "image/png";
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff) return "image/jpeg";
        if (bytes.length >= 5 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-') return "application/pdf";
        return null;
    }

    private boolean startsWith(byte[] value, byte[] prefix) {
        for (int i = 0; i < prefix.length; i++) if (value[i] != prefix[i]) return false;
        return true;
    }

    private void restrictPermissions(Path path, boolean directory) {
        try {
            Set<PosixFilePermission> permissions = directory
                    ? Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)
                    : Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, permissions);
        } catch (UnsupportedOperationException | IOException ignored) {
        }
    }

    public record StoredDocument(UUID id, String storageKey, String originalFilename, String contentType, long sizeBytes) {}
}
