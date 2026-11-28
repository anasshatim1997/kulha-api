package ma.kulha.merchant.verification;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class DocumentVerificationServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void storesDocumentsEncryptedAndReadsThemBack() throws Exception {
        byte[] original = new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1, 2, 3};
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        DocumentVerificationService service = new DocumentVerificationService(temporaryDirectory.toString(), 1024, key);
        var upload = new MockMultipartFile("file", "../../identity.jpg", "image/jpeg", original);

        var stored = service.store(UUID.randomUUID(), upload);
        byte[] encrypted = Files.readAllBytes(Path.of(stored.storageKey()));

        assertNotEquals(java.util.Arrays.toString(original), java.util.Arrays.toString(encrypted));
        assertArrayEquals(original, service.read(stored.storageKey()));
        assertEquals("identity.jpg", stored.originalFilename());
    }

    @Test
    void rejectsFilesWhoseSignatureDoesNotMatchAnAllowedType() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        DocumentVerificationService service = new DocumentVerificationService(temporaryDirectory.toString(), 1024, key);
        var upload = new MockMultipartFile("file", "identity.pdf", "application/pdf", "not a pdf".getBytes());

        assertThrows(IllegalArgumentException.class, () -> service.store(UUID.randomUUID(), upload));
    }

    @Test
    void refusesToStoreDocumentsWithoutAnEncryptionKey() {
        DocumentVerificationService service = new DocumentVerificationService(temporaryDirectory.toString(), 1024, "");

        var upload = new MockMultipartFile("file", "identity.jpg", "image/jpeg", new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff});

        assertThrows(IllegalStateException.class, () -> service.store(UUID.randomUUID(), upload));
    }
}
