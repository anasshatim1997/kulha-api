package ma.kulha.merchant.verification;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.ResponseEntity;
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
    @GetMapping("/admin/merchants/{merchantId}/document-requests")
    List<DocumentVerificationDtos.DocumentRequestView> adminRequests(@PathVariable UUID merchantId) { return api.adminRequests(merchantId); }

    @GetMapping("/merchants/me/document-requests")
    List<DocumentVerificationDtos.DocumentRequestView> ownRequests(@AuthenticationPrincipal Jwt jwt) { return api.ownRequests(UUID.fromString(jwt.getSubject())); }

    @PostMapping("/merchants/me/document-requests")
    @ResponseStatus(HttpStatus.CREATED)
    DocumentVerificationDtos.DocumentRequestView requestOwn(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DocumentVerificationDtos.RequestDocumentRequest request) {
        return api.requestOwn(UUID.fromString(jwt.getSubject()), request);
    }
    @PostMapping(value="/merchants/me/document-requests/{requestId}/documents",consumes="multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    DocumentVerificationDtos.DocumentView upload(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID requestId,@RequestPart("file") MultipartFile file) { return api.upload(UUID.fromString(jwt.getSubject()),requestId,file); }
    @GetMapping("/admin/merchants/{merchantId}/documents")
    List<DocumentVerificationDtos.DocumentView> adminDocuments(@PathVariable UUID merchantId) { return api.adminDocuments(merchantId); }
    @GetMapping("/admin/documents/{documentId}/content")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID documentId) {
        var document = api.download(UUID.fromString(jwt.getSubject()), documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.contentType()))
                .contentLength(document.content().length)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(document.filename()).build().toString())
                .body(document.content());
    }

    @PostMapping("/admin/documents/{documentId}/review")
    DocumentVerificationDtos.DocumentView review(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID documentId,@Valid @RequestBody DocumentVerificationDtos.ReviewDocumentRequest request) { return api.review(UUID.fromString(jwt.getSubject()),documentId,request); }
}