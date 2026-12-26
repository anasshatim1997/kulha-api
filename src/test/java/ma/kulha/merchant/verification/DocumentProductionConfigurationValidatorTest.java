package ma.kulha.merchant.verification;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class DocumentProductionConfigurationValidatorTest {
    private static final String VALID_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void startsWithTheDefaultProfileOnlyWhenProductionSecurityConfigurationIsValid() {
        new ApplicationContextRunner()
                .withUserConfiguration(DocumentProductionConfigurationValidator.class)
                .withPropertyValues(
                        "kulha.documents.encryption-key-base64=" + VALID_KEY,
                        "kulha.documents.scanner.enabled=true")
                .run(context -> assertDoesNotThrow(() -> context.getBean(DocumentProductionConfigurationValidator.class)));
    }

    @Test
    void defaultProfileFailsStartupWithoutProductionEncryptionConfiguration() {
        new ApplicationContextRunner()
                .withUserConfiguration(DocumentProductionConfigurationValidator.class)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalStateException.class);
                });
    }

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
