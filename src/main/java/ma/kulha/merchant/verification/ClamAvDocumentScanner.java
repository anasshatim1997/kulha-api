package ma.kulha.merchant.verification;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "kulha.documents.scanner", name = "enabled", havingValue = "true")
public class ClamAvDocumentScanner implements DocumentScanner {
    private final String host;
    private final int port;
    private final int timeoutMillis;

    public ClamAvDocumentScanner(
            @Value("\${kulha.documents.scanner.host:localhost}") String host,
            @Value("\${kulha.documents.scanner.port:3310}") int port,
            @Value("\${kulha.documents.scanner.timeout-ms:10000}") int timeoutMillis) {
        this.host = host;
        this.port = port;
        this.timeoutMillis = timeoutMillis;
    }

    @Override
    public void scan(byte[] document) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);
            try (DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                 BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))) {
                output.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
                int offset = 0;
                while (offset < document.length) {
                    int length = Math.min(64 * 1024, document.length - offset);
                    output.writeInt(length);
                    output.write(document, offset, length);
                    offset += length;
                }
                output.writeInt(0);
                output.flush();
                String result = input.readLine();
                if (result == null) throw new IOException("Malware scanner returned no result");
                if (result.endsWith(" FOUND")) throw new IllegalArgumentException("Document failed malware scanning");
                if (!result.endsWith(" OK")) throw new IOException("Malware scanner failed");
            }
        }
    }
}
