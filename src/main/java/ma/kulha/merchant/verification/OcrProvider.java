package ma.kulha.merchant.verification;
import java.util.Map;
public interface OcrProvider {
    Map<String, Object> extract(byte[] document, String contentType, String documentType);
}