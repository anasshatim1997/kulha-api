package ma.kulha.merchant.verification;

import java.io.IOException;

public interface DocumentScanner {
    void scan(byte[] document) throws IOException;
}
