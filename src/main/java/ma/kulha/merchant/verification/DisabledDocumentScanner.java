package ma.kulha.merchant.verification;

import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;

@Component
@Profile({"default", "local", "dev", "test"})
@ConditionalOnProperty(prefix = "kulha.documents.scanner", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DisabledDocumentScanner implements DocumentScanner {
    @Override
    public void scan(byte[] document) throws IOException {
    }
}
