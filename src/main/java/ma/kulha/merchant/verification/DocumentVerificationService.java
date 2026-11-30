package ma.kulha.merchant.verification;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentVerificationService {
    private static final byte[] PNG_SIGNATURE = new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
    private static final int NONCE_LENGTH = 12;
    private final Path root;
    private final long maxBytes;
    private final SecretKeySpec encryptionKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public DocumentVerificationService(
            @Value("${kulha.documents.storage-path:./private-documents}") String storagePath,
            @Value("${kulha.documents.max-bytes:10485760}") long maxBytes,
            @Value("${kulha.documents.encryption-key-base64:}") String encryptionKeyBase64) {
        this.root = Path.of(storagePath).toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
        if (encryptionKeyBase64 == null || encryptionKeyBase64.isBlank()) {
            this.encryptionKey = null;
        } else {
            byte[] key = Base64.getDecoder().decode(encryptionKeyBase64.trim());
            if (key.length != 32) throw new IllegalArgumentException("Document encryption key must decode to exactly 32 bytes");
            this.encryptionKey = new SecretKeySpec(key, "AES");
        }
    }

    public StoredDocument store(UUID merchantId, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("A document is required");
        if (file.getSize() > maxBytes) throw new IllegalArgumentException("Document exceeds maximum size");
        byte[] bytes = file.getBytes();
        if (bytes.length > maxBytes) throw new IllegalArgumentException("Document exceeds maximum size");
        String type = detectContentType(bytes);
        if (type == null) throw new IllegalArgumentException("Only valid JPEG, PNG and PDF files are accepted");
        String suppliedName = file.getOriginalFilename() == null ? "document" : file.getOriginalFilename();
        String safeName = suppliedName.replace((char) 92, '/').replaceAll("[\\p{Cntrl}]", "");
        String filename = safeName.substring(safeName.lastIndexOf('/') + 1);
        if (filename.isBlank()) filename = "document";
        if (filename.length() > 255) filename = filename.substring(filename.length() - 255);
        UUID id = UUID.randomUUID();
        Path directory = root.resolve(merchantId.toString()).normalize();
        if (!directory.startsWith(root)) throw new IllegalArgumentException("Invalid storage location");
        Files.createDirectories(directory);
        restrictPermissions(directory, true);
        Path target = directory.resolve(id.toString()).normalize();
        if (!target.startsWith(directory)) throw new IllegalArgumentException("Invalid storage location");
        Files.write(target, encrypt(bytes), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        restrictPermissions(target, false);
        return new StoredDocument(id, target.toString(), filename, type, bytes.length);
    }

    public byte[] read(String storageKey) throws IOException {
        Path path = Path.of(storageKey).toAbsolutePath().normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IllegalArgumentException("Document not found");
        if (!path.toRealPath().startsWith(root.toRealPath())) throw new IllegalArgumentException("Document not found");
        return decrypt(Files.readAllBytes(path));
    }

    public void delete(String storageKey) throws IOException {
        Path path = Path.of(storageKey).toAbsolutePath().normalize();
        if (path.startsWith(root) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) Files.deleteIfExists(path);
    }

    private byte[] encrypt(byte[] plainText) {
        if (encryptionKey == null) throw new IllegalStateException("Document encryption is not configured");
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            secureRandom.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(plainText);
            byte[] result = new byte[nonce.length + encrypted.length];
            System.arraycopy(nonce, 0, result, 0, nonce.length);
            System.arraycopy(encrypted, 0, result, nonce.length, encrypted.length);
            return result;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to encrypt document", e);
        }
    }

    private byte[] decrypt(byte[] encrypted) {
        if (encryptionKey == null) throw new IllegalStateException("Document encryption is not configured");
        if (encrypted.length <= NONCE_LENGTH) throw new IllegalStateException("Stored document is invalid");
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            System.arraycopy(encrypted, 0, nonce, 0, nonce.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(128, nonce));
            return cipher.doFinal(encrypted, NONCE_LENGTH, encrypted.length - NONCE_LENGTH);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to decrypt document", e);
        }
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
