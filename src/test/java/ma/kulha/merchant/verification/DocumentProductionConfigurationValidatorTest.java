package ma.kulha.merchant.verification;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class DocumentProductionConfigurationValidatorTest {
    private static final String VALID_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void acceptsProductionConfigurationWithEncryptionAndScanningEnabled() {
        assertDoesNotThrow(() -> new DocumentProductionConfigurationValidator(VALID_KEY, true));
    }

    @Test
    void rejectsMissingProductionEncryptionKey() {
        assertThrows(IllegalStateException.class,
                () -> new DocumentProductionConfigurationValidator("", true));
    }

    @Test
    void rejectsMalformedProductionEncryptionKey() {
        assertThrows(IllegalStateException.class,
                () -> new DocumentProductionConfigurationValidator("not-base64", true));
    }

    @Test
    void rejectsProductionEncryptionKeyWithWrongLength() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class,
                () -> new DocumentProductionConfigurationValidator(shortKey, true));
    }

    @Test
    void rejectsProductionConfigurationWithoutMalwareScanning() {
        assertThrows(IllegalStateException.class,
                () -> new DocumentProductionConfigurationValidator(VALID_KEY, false));
    }
}
