package ma.kulha.merchant.interfaces.rest;

import jakarta.validation.Valid;

import java.util.Objects;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import ma.kulha.merchant.application.MerchantDocumentService;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentRequest;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentTeamMessageRequest;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentReviewRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import ma.kulha.merchant.application.MerchantService;
import ma.kulha.admin.application.AuditApi;
import ma.kulha.merchant.interfaces.dto.MerchantApprovalRequest;
import ma.kulha.merchant.application.PageResult;
import ma.kulha.merchant.application.AdminMerchantView;
import ma.kulha.merchant.domain.model.MerchantStatus;
import ma.kulha.merchant.interfaces.dto.AdminMerchantResponse;
import ma.kulha.merchant.interfaces.dto.DecisionReasonRequest;
import ma.kulha.shared.web.PageResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Only users with the ADMIN role reach this controller (see SecurityConfig). */
@RestController
@RequestMapping("/api/v1/admin/merchants")
public class AdminMerchantController {

    private static final int MAX_PAGE_SIZE = 50;

    private final MerchantService merchants;
    private final AuditApi audit;
    private final MerchantDocumentService documents;

    AdminMerchantController(MerchantService merchants, AuditApi audit, MerchantDocumentService documents) {
        this.merchants = merchants;
        this.audit = audit;
        this.documents = documents;
    }

    @GetMapping
    PageResponse<AdminMerchantResponse> list(@RequestParam(required = false) MerchantStatus status,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        PageResult<AdminMerchantView> result = merchants.list(status, safePage, safeSize);
        return new PageResponse<>(
                result.items().stream().map(AdminMerchantResponse::from).toList(),
                safePage, safeSize, result.total());
    }

    @GetMapping("/{id}")
    AdminMerchantResponse get(@PathVariable UUID id) {
        return AdminMerchantResponse.from(merchants.get(id));
    }

    @GetMapping("/{id}/documents")
    java.util.List<MerchantDocumentService.Requirement> documents(@PathVariable UUID id) {
        return documents.listForAdmin(id);
    }

    @GetMapping("/{id}/document-message")
    ResponseEntity<MerchantDocumentService.TeamMessage> documentMessage(@PathVariable UUID id) {
        return documents.latestTeamMessage(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/document-message")
    MerchantDocumentService.TeamMessage publishDocumentMessage(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody MerchantDocumentTeamMessageRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        return documents.publishTeamMessage(adminId, id, request.message());
    }

    @PostMapping("/{id}/documents")
    MerchantDocumentService.Requirement requestDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody MerchantDocumentRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        MerchantDocumentService.Requirement created = documents.requestAdditional(adminId, id, request);
        String reason = "Document requested: " + request.title().trim();
        if (request.instructions() != null && !request.instructions().isBlank()) reason += ". " + request.instructions().trim();
        if (reason.length() > 500) reason = reason.substring(0, 500);
        if (request.required()) merchants.requestDocumentsIfPending(adminId, id, reason);
        return created;
    }

    @PostMapping("/{id}/documents/{requirementId}/review")
    MerchantDocumentService.Requirement reviewDocument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @PathVariable UUID requirementId, @Valid @RequestBody MerchantDocumentReviewRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        MerchantDocumentService.Requirement updated = documents.review(adminId, id, requirementId, request);
        if (request.action() == MerchantDocumentReviewRequest.Action.REQUEST_REUPLOAD) {
            String reason = "A replacement document is required: " + updated.title();
            if (request.note() != null && !request.note().isBlank()) reason += ". " + request.note().trim();
            if (reason.length() > 500) reason = reason.substring(0, 500);
            if (updated.required()) merchants.requestDocumentsIfPending(adminId, id, reason);
        } else if (documents.allRequiredAccepted(id)) {
            merchants.requiredDocumentsAccepted(adminId, id);
        }
        return updated;
    }

    @GetMapping("/{id}/documents/{requirementId}/file")
    ResponseEntity<byte[]> documentFile(@PathVariable UUID id, @PathVariable UUID requirementId) {
        return fileResponse(documents.latestFile(id, requirementId));
    }

    private static ResponseEntity<byte[]> fileResponse(MerchantDocumentService.DocumentFile file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(file.fileName(), StandardCharsets.UTF_8).build());
        headers.setCacheControl("private, no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        return new ResponseEntity<>(file.bytes(), headers, HttpStatus.OK);
    }

    @PostMapping("/{id}/approve")
    AdminMerchantResponse approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                  @Valid @RequestBody(required = false) MerchantApprovalRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        if (!documents.allRequiredAccepted(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Every required merchant document must be accepted before approval.");
        }
        AdminMerchantResponse response = AdminMerchantResponse.from(merchants.approve(adminId, id, request == null ? null : request.reason()));
        appendInternalNote(adminId, id, request == null ? null : request.internalNote());
        return response;
    }

    @PostMapping("/{id}/request-information")
    AdminMerchantResponse requestInformation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                 @Valid @RequestBody DecisionReasonRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        AdminMerchantResponse response = AdminMerchantResponse.from(merchants.requestInformation(adminId, id, request.reason()));
        appendInternalNote(adminId, id, request.internalNote());
        return response;
    }

    @PostMapping("/{id}/reject")
    AdminMerchantResponse reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                 @Valid @RequestBody DecisionReasonRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        AdminMerchantResponse response = AdminMerchantResponse.from(merchants.reject(adminId, id, request.reason()));
        appendInternalNote(adminId, id, request.internalNote());
        return response;
    }

    @PostMapping("/{id}/suspend")
    AdminMerchantResponse suspend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                 @Valid @RequestBody DecisionReasonRequest request) {
        UUID adminId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        AdminMerchantResponse response = AdminMerchantResponse.from(merchants.suspend(adminId, id, request.reason()));
        appendInternalNote(adminId, id, request.internalNote());
        return response;
    }

    private void appendInternalNote(UUID adminId, UUID merchantId, String note) {
        if (note != null && !note.isBlank()) {
            audit.append(adminId, "MERCHANT_REVIEW_INTERNAL_NOTE", "MERCHANT", merchantId.toString(), note.trim(), "SUCCESS");
        }
    }
}
