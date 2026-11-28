package ma.kulha.merchant.verification;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class DocumentVerificationController {
    private final DocumentVerificationApi api;
    public DocumentVerificationController(DocumentVerificationApi api) { this.api = api; }

    @PostMapping("/admin/merchants/{merchantId}/document-requests")
    @ResponseStatus(HttpStatus.CREATED)
    DocumentVerificationDtos.DocumentRequestView request(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID merchantId, @Valid @RequestBody DocumentVerificationDtos.RequestDocumentRequest request) {
        return api.request(UUID.fromString(jwt.getSubject()),merchantId,request);
    }
    @GetMapping("/merchants/me/document-requests")
    List<DocumentVerificationDtos.DocumentRequestView> ownRequests(@AuthenticationPrincipal Jwt jwt) { return api.ownRequests(UUID.fromString(jwt.getSubject())); }
    @PostMapping(value="/merchants/me/document-requests/{requestId}/documents",consumes="multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    DocumentVerificationDtos.DocumentView upload(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID requestId,@RequestPart("file") MultipartFile file) { return api.upload(UUID.fromString(jwt.getSubject()),requestId,file); }
    @GetMapping("/admin/merchants/{merchantId}/documents")
    List<DocumentVerificationDtos.DocumentView> adminDocuments(@PathVariable UUID merchantId) { return api.adminDocuments(merchantId); }
    @PostMapping("/admin/documents/{documentId}/review")
    DocumentVerificationDtos.DocumentView review(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID documentId,@Valid @RequestBody DocumentVerificationDtos.ReviewDocumentRequest request) { return api.review(UUID.fromString(jwt.getSubject()),documentId,request); }
}