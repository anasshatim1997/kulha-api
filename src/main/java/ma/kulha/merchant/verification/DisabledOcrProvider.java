package ma.kulha.merchant.verification;
import java.util.Map;
import org.springframework.stereotype.Component;
@Component
public class DisabledOcrProvider implements OcrProvider {
    @Override public Map<String, Object> extract(byte[] document, String contentType, String documentType) {
        return Map.of("status", "NOT_CONFIGURED");
    }
}