package ma.kulha.merchant.verification;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
@Component
@ConditionalOnProperty(prefix = "kulha.documents.ocr", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DisabledOcrProvider implements OcrProvider {
    @Override public Map<String, Object> extract(byte[] document, String contentType, String documentType) {
        return Map.of("status", "NOT_CONFIGURED");
    }
}