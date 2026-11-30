package ma.kulha.merchant.verification;

import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "kulha.documents.scanner", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DisabledDocumentScanner implements DocumentScanner {
    @Override
    public void scan(byte[] document) throws IOException {
    }
}
