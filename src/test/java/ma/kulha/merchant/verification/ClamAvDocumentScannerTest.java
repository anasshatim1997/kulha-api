package ma.kulha.merchant.verification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ClamAvDocumentScannerTest {
    @Test
    void streamsDocumentBytesUsingTheRawInstreamProtocol() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<String> receivedCommand = CompletableFuture.supplyAsync(() -> receive(server, "stream: OK\n"));
            new ClamAvDocumentScanner("127.0.0.1", server.getLocalPort(), 2000).scan(new byte[]{1, 2, 3, 4});

            assertEquals("INSTREAM", receivedCommand.get(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void rejectsDocumentsFlaggedByClamAv() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<String> receivedCommand = CompletableFuture.supplyAsync(() -> receive(server, "stream: Eicar-Test-Signature FOUND\n"));

            assertThrows(IllegalArgumentException.class,
                    () -> new ClamAvDocumentScanner("127.0.0.1", server.getLocalPort(), 2000).scan(new byte[]{1, 2, 3, 4}));
            assertEquals("INSTREAM", receivedCommand.get(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void failsClosedWhenScannerIsUnavailable() {
        assertThrows(java.io.IOException.class,
                () -> new ClamAvDocumentScanner("127.0.0.1", 1, 200).scan(new byte[]{1, 2, 3}));
    }

    @Test
    void failsClosedWhenScannerResponseTimesOut() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<Void> connected = CompletableFuture.runAsync(() -> {
                try (Socket socket = server.accept()) {
                    socket.getInputStream().readNBytes(10);
                    Thread.sleep(500);
                } catch (Exception ignored) {
                }
            });
            assertThrows(java.net.SocketTimeoutException.class,
                    () -> new ClamAvDocumentScanner("127.0.0.1", server.getLocalPort(), 100)
                            .scan(new byte[]{1, 2, 3}));
            connected.get(2, TimeUnit.SECONDS);
        }
    }

    private String receive(ServerSocket server, String response) {
        try (Socket socket = server.accept();
             DataInputStream input = new DataInputStream(socket.getInputStream());
             OutputStream output = socket.getOutputStream()) {
            StringBuilder command = new StringBuilder();
            int value;
            while ((value = input.read()) != 0) command.append((char) value);
            int length;
            while ((length = input.readInt()) > 0) input.readNBytes(length);
            output.write(response.getBytes(StandardCharsets.US_ASCII));
            output.flush();
            return command.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
