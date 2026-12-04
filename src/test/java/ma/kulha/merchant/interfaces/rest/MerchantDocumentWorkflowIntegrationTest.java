package ma.kulha.merchant.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import ma.kulha.identity.domain.model.Role;
import ma.kulha.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class MerchantDocumentWorkflowIntegrationTest extends AbstractApiIntegrationTest {

    private static String requirementId(String json, String code) {
        int codeIndex = json.indexOf("\"code\":\"" + code + "\"");
        assertThat(codeIndex).isGreaterThanOrEqualTo(0);
        int idStart = json.lastIndexOf("\"id\":\"", codeIndex);
        assertThat(idStart).isGreaterThanOrEqualTo(0);
        idStart += 6;
        int idEnd = json.indexOf('"', idStart);
        return json.substring(idStart, idEnd);
    }
    @Test
    void merchantCanUploadAndAdminCanAcceptARequiredDocument() throws Exception {
        String merchantId = applyAs("documents-owner@example.com", "Boulangerie Atlas");
        String ownerToken = tokenForEmail("documents-owner@example.com");
        String adminToken = tokenFor(createUser("documents-admin@example.com", true, Role.ADMIN));

        MockHttpServletResponse initial = doGet("/api/v1/merchants/me/documents", ownerToken);
        assertThat(initial.getStatus()).isEqualTo(200);
        assertThat(initial.getContentAsString()).isEqualTo("[]");

        MockHttpServletResponse cnieRequest = doPost("/api/v1/admin/merchants/" + merchantId + "/documents",
                """
                {"title":"Carte nationale d’identité (CNIE)","instructions":"Recto et verso, lisibles et en cours de validité.",
                 "required":true,"dueAt":null}
                """, adminToken);
        assertThat(cnieRequest.getStatus()).isEqualTo(200);
        String cnieJson = cnieRequest.getContentAsString();
        int codeStart = cnieJson.indexOf("\"code\":\"") + 8;
        String cnieCode = cnieJson.substring(codeStart, cnieJson.indexOf('"', codeStart));
        String cnieId = requirementId(cnieJson, cnieCode);
        byte[] pdf = "%PDF-1.7\\nKULHA document".getBytes(StandardCharsets.US_ASCII);
        String payload = """
                {"fileName":"cnie.pdf","contentType":"application/pdf","contentBase64":"%s"}
                """.formatted(Base64.getEncoder().encodeToString(pdf));

        MockHttpServletResponse uploaded = doPost(
                "/api/v1/merchants/me/documents/" + cnieId + "/upload", payload, ownerToken);
        assertThat(uploaded.getStatus()).isEqualTo(200);
        assertThat(uploaded.getContentAsString()).contains("\\"status\\":\\"SUBMITTED\\"").contains("cnie.pdf");

        MockHttpServletResponse adminList = doGet("/api/v1/admin/merchants/" + merchantId + "/documents", adminToken);
        assertThat(adminList.getStatus()).isEqualTo(200);
        assertThat(adminList.getContentAsString()).contains("cnie.pdf");

        MockHttpServletResponse accepted = doPost(
                "/api/v1/admin/merchants/" + merchantId + "/documents/" + cnieId + "/review",
                "{\\"action\\":\\"ACCEPT\\"}", adminToken);
        assertThat(accepted.getStatus()).isEqualTo(200);
        assertThat(accepted.getContentAsString()).contains("\\"status\\":\\"ACCEPTED\\"");

        MockHttpServletResponse file = doGet(
                "/api/v1/admin/merchants/" + merchantId + "/documents/" + cnieId + "/file", adminToken);
        assertThat(file.getStatus()).isEqualTo(200);
        assertThat(file.getContentType()).isEqualTo("application/pdf");
        assertThat(new String(file.getContentAsByteArray(), StandardCharsets.US_ASCII)).startsWith("%PDF-1.7");
    }

    @Test
    void adminCanPublishASharedMessageVisibleOnlyToThatMerchant() throws Exception {
        applyAs("documents-message-owner@example.com", "Boulangerie Message");
        String ownerToken = tokenForEmail("documents-message-owner@example.com");
        String merchantId = merchantIdForEmail("documents-message-owner@example.com");
        String adminToken = tokenFor(createUser("documents-message-admin@example.com", true, Role.ADMIN));

        MockHttpServletResponse published = doPost("/api/v1/admin/merchants/" + merchantId + "/document-message",
                "{\"message\":\"Merci de transmettre des copies lisibles des documents demandés.\"}", adminToken);
        assertThat(published.getStatus()).isEqualTo(200);
        assertThat(published.getContentAsString()).contains("Merci de transmettre", "authorFirstName", "createdAt");

        MockHttpServletResponse visible = doGet("/api/v1/merchants/me/document-message", ownerToken);
        assertThat(visible.getStatus()).isEqualTo(200);
        assertThat(visible.getContentAsString()).contains("Merci de transmettre", "authorFirstName", "createdAt");
    }

    @Test
    void approvalIsBlockedUntilEveryRequiredDocumentIsAccepted() throws Exception {
        String merchantId = applyAs("documents-gate-owner@example.com", "Boulangerie Atlas");
        String adminToken = tokenFor(createUser("documents-gate-admin@example.com", true, Role.ADMIN));

        MockHttpServletResponse response = doPostEmpty(
                "/api/v1/admin/merchants/" + merchantId + "/approve", adminToken);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("Every required merchant document must be accepted");
    }

    @Test
    void adminCanRequestAnotherRequiredDocumentWithInstructionsAndDeadline() throws Exception {
        String merchantId = applyAs("documents-request-owner@example.com", "Cafe Atlas");
        String ownerToken = tokenForEmail("documents-request-owner@example.com");
        String adminToken = tokenFor(createUser("documents-request-admin@example.com", true, Role.ADMIN));

        MockHttpServletResponse requested = doPost("/api/v1/admin/merchants/" + merchantId + "/documents",
                """
                {"title":"Justificatif du local","instructions":"Photo nette de la façade avec le numéro visible.",
                 "required":true,"dueAt":"2026-12-10T23:59:59Z"}
                """, adminToken);

        assertThat(requested.getStatus()).isEqualTo(200);
        assertThat(requested.getContentAsString()).contains("Justificatif du local", "REQUESTED");
        assertThat(doGet("/api/v1/merchants/me", ownerToken).getContentAsString())
                .contains("\\"status\\":\\"INFO_REQUIRED\\"");
        assertThat(doGet("/api/v1/merchants/me/documents", ownerToken).getContentAsString())
                .contains("Justificatif du local", "Photo nette de la façade", "2026-12-10T23:59:59Z");
        assertThat(emails.sent()).hasSize(1);
    }
}
