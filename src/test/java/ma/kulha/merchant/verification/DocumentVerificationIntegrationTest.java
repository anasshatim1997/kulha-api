package ma.kulha.merchant.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import java.io.IOException;
import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import ma.kulha.identity.domain.model.User;
import ma.kulha.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

@Import(DocumentVerificationIntegrationTest.ScannerConfiguration.class)
@TestPropertySource(properties = {
        "kulha.documents.encryption-key-base64=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "kulha.documents.storage-path=target/test-private-documents"
})
class DocumentVerificationIntegrationTest extends AbstractApiIntegrationTest {
    private static final AtomicInteger SCANS = new AtomicInteger();
    private static final AtomicBoolean REJECT_NEXT = new AtomicBoolean();

    @BeforeEach
    void resetScanner() {
        SCANS.set(0);
        REJECT_NEXT.set(false);
    }

    @Test
    void merchantCreatesRequestAndUploadsMultipartDocumentThroughTheController() throws Exception {
        User owner = createUser("document-upload-contract@example.test", true);
        String token = tokenFor(owner);
        MockHttpServletResponse application = doPost("/api/v1/merchants/apply", profileJson("Document Bakery"), token);
        assertThat(application.getStatus()).isEqualTo(201);

        MockHttpServletResponse request = doPost("/api/v1/merchants/me/document-requests",
                """
                {"documentType":"CNIE","description":"Please verify the merchant identity document."}
                """, token);
        assertThat(request.getStatus()).isEqualTo(201);
        String requestId = field(request, "id");

        MockMultipartFile file = new MockMultipartFile("file", "identity.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.7\nKULHA test identity document\n%%EOF".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        MockHttpServletResponse uploaded = mvc.perform(multipart(
                        "/api/v1/merchants/me/document-requests/" + requestId + "/documents")
                .file(file)
                .header("Authorization", "Bearer " + token)).andReturn().getResponse();

        assertThat(uploaded.getStatus()).isEqualTo(201);
        assertThat(uploaded.getContentAsString()).contains("\"status\":\"UPLOADED\"");
        assertThat(SCANS.get()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM merchant.merchant_documents WHERE request_id=:id")
                .param("id", java.util.UUID.fromString(requestId)).query(Long.class).single()).isEqualTo(1L);
        assertThat(jdbc.sql("SELECT status FROM merchant.merchant_document_requests WHERE id=:id")
                .param("id", java.util.UUID.fromString(requestId)).query(String.class).single()).isEqualTo("SUBMITTED");
    }

    @Test
    void scannerFailureRejectsMultipartUploadWithoutPersistingADocument() throws Exception {
        User owner = createUser("document-scan-failure@example.test", true);
        String token = tokenFor(owner);
        MockHttpServletResponse application = doPost("/api/v1/merchants/apply", profileJson("Scanner Test Bakery"), token);
        assertThat(application.getStatus()).isEqualTo(201);
        MockHttpServletResponse request = doPost("/api/v1/merchants/me/document-requests",
                """
                {"documentType":"CNIE","description":"Please verify the merchant identity document."}
                """, token);
        assertThat(request.getStatus()).isEqualTo(201);
        String requestId = field(request, "id");
        REJECT_NEXT.set(true);

        MockMultipartFile file = new MockMultipartFile("file", "identity.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.7\nKULHA infected test payload\n%%EOF".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ServletException scannerFailure = org.junit.jupiter.api.Assertions.assertThrows(ServletException.class,
                () -> mvc.perform(multipart(
                                "/api/v1/merchants/me/document-requests/" + requestId + "/documents")
                        .file(file)
                        .header("Authorization", "Bearer " + token)).andReturn());
        assertThat(scannerFailure).hasRootCauseMessage("Simulated malware detection");
        assertThat(SCANS.get()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM merchant.merchant_documents WHERE request_id=:id")
                .param("id", java.util.UUID.fromString(requestId)).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT status FROM merchant.merchant_document_requests WHERE id=:id")
                .param("id", java.util.UUID.fromString(requestId)).query(String.class).single()).isEqualTo("REQUESTED");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ScannerConfiguration {
        @Bean
        @Primary
        DocumentScanner integrationDocumentScanner() {
            return document -> {
                SCANS.incrementAndGet();
                if (REJECT_NEXT.compareAndSet(true, false)) throw new IOException("Simulated malware detection");
            };
        }
    }
}
