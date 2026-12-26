package ma.kulha.merchant.verification;

import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod | production | (!local & !dev & !test)")
final class DocumentProductionConfigurationValidator {
    DocumentProductionConfigurationValidator(
            @Value("${kulha.documents.encryption-key-base64:}") String encryptionKeyBase64,
            @Value("${kulha.documents.scanner.enabled:false}") boolean scannerEnabled) {
        if (encryptionKeyBase64 == null || encryptionKeyBase64.isBlank()) {
            throw new IllegalStateException("KULHA_DOCUMENTS_ENCRYPTION_KEY_BASE64 is required outside local, development and test profiles.");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encryptionKeyBase64.trim());
        } catch (IllegalArgumentException invalidBase64) {
            throw new IllegalStateException("KULHA_DOCUMENTS_ENCRYPTION_KEY_BASE64 must be valid Base64 outside local, development and test profiles.", invalidBase64);
        }
        if (key.length != 32) {
            throw new IllegalStateException("KULHA_DOCUMENTS_ENCRYPTION_KEY_BASE64 must decode to exactly 32 bytes.");
        }
        if (!scannerEnabled) {
            throw new IllegalStateException("KULHA_DOCUMENT_SCANNER_ENABLED must be true outside local, development and test profiles.");
        }
    }
}
