package ma.kulha.merchant.interfaces.rest;

import jakarta.validation.Valid;

import java.util.Objects;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import ma.kulha.merchant.application.MerchantDocumentService;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentUploadRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import ma.kulha.merchant.application.MerchantService;
import ma.kulha.merchant.application.MerchantStaffService;
import ma.kulha.merchant.interfaces.dto.AddMerchantStaffRequest;
import ma.kulha.merchant.interfaces.dto.UpdateMerchantStaffRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.List;
import ma.kulha.merchant.interfaces.dto.MerchantProfileRequest;
import ma.kulha.merchant.interfaces.dto.MerchantResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/merchants")
public class MerchantController {

    private final MerchantService merchants;
    private final MerchantStaffService staff;
    private final MerchantDocumentService documents;

    MerchantController(MerchantService merchants, MerchantStaffService staff, MerchantDocumentService documents) {
        this.merchants = merchants;
        this.staff = staff;
        this.documents = documents;
    }

    @PostMapping("/apply")
    ResponseEntity<MerchantResponse> apply(@AuthenticationPrincipal Jwt jwt,
                                           @Valid @RequestBody MerchantProfileRequest request) {
        var merchant = merchants.apply(UUID.fromString(Objects.requireNonNull(jwt.getSubject())), request.toProfile());
        return ResponseEntity.status(HttpStatus.CREATED).body(MerchantResponse.from(merchant));
    }

    @GetMapping("/me")
    MerchantResponse me(@AuthenticationPrincipal Jwt jwt) {
        return MerchantResponse.from(merchants.getOwn(UUID.fromString(Objects.requireNonNull(jwt.getSubject()))));
    }


    @GetMapping("/me/documents")
    List<MerchantDocumentService.Requirement> myDocuments(@AuthenticationPrincipal Jwt jwt) {
        return documents.listOwn(UUID.fromString(Objects.requireNonNull(jwt.getSubject())));
    }

    @GetMapping("/me/document-message")
    ResponseEntity<MerchantDocumentService.TeamMessage> myDocumentMessage(@AuthenticationPrincipal Jwt jwt) {
        return documents.latestTeamMessageForOwner(UUID.fromString(Objects.requireNonNull(jwt.getSubject())))
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/me/documents/{requirementId}/upload")
    MerchantDocumentService.Requirement uploadDocument(@AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID requirementId, @Valid @RequestBody MerchantDocumentUploadRequest request) {
        return documents.uploadOwn(UUID.fromString(Objects.requireNonNull(jwt.getSubject())), requirementId, request);
    }

    @GetMapping("/me/documents/{requirementId}/file")
    ResponseEntity<byte[]> myDocumentFile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID requirementId) {
        var file = documents.latestFile(
                merchants.getOwn(UUID.fromString(Objects.requireNonNull(jwt.getSubject()))).id(), requirementId);
        return fileResponse(file);
    }

    @GetMapping("/me/staff")
    List<MerchantStaffService.StaffMember> staff(@AuthenticationPrincipal Jwt jwt) {
        return staff.list(UUID.fromString(Objects.requireNonNull(jwt.getSubject())));
    }

    @PostMapping("/me/staff")
    ResponseEntity<MerchantStaffService.StaffMember> addStaff(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AddMerchantStaffRequest request) {
        var member = staff.addPickupStaff(UUID.fromString(Objects.requireNonNull(jwt.getSubject())), request.email(),
                request.canValidatePickups(), request.canViewOrders(), request.canManageOffers());
        return ResponseEntity.status(HttpStatus.CREATED).body(member);
    }

    @PutMapping("/me/staff/{userId}")
    MerchantStaffService.StaffMember updateStaffPermissions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId,
            @Valid @RequestBody UpdateMerchantStaffRequest request) {
        return staff.updatePermissions(UUID.fromString(Objects.requireNonNull(jwt.getSubject())), userId,
                request.canValidatePickups(), request.canViewOrders(), request.canManageOffers());
    }

    @DeleteMapping("/me/staff/{userId}")
    ResponseEntity<Void> removeStaff(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
        staff.remove(UUID.fromString(Objects.requireNonNull(jwt.getSubject())), userId);
        return ResponseEntity.noContent().build();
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

    @PutMapping("/me")
    MerchantResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MerchantProfileRequest request) {
        return MerchantResponse.from(merchants.updateOwn(UUID.fromString(Objects.requireNonNull(jwt.getSubject())), request.toProfile()));
    }
}
