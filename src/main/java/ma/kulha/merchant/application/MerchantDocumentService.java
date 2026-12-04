package ma.kulha.merchant.application;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import ma.kulha.admin.application.AuditApi;
import ma.kulha.merchant.domain.model.Merchant;
import ma.kulha.merchant.domain.repository.MerchantRepository;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentRequest;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentReviewRequest;
import ma.kulha.merchant.interfaces.dto.MerchantDocumentUploadRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MerchantDocumentService {
    public static final int MAX_FILE_BYTES = 10 * 1024 * 1024;

    // Every requirement is explicitly requested by the review team for an individual
    // merchant. CNIE and other document types are not created automatically.
    private final JdbcClient jdbc;
    private final MerchantRepository merchants;
    private final AuditApi audit;
    private final Clock clock;

    MerchantDocumentService(JdbcClient jdbc, MerchantRepository merchants, AuditApi audit, Clock clock) {
        this.jdbc = jdbc;
        this.merchants = merchants;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public List<Requirement> listOwn(UUID ownerId) {
        Merchant merchant = merchants.findByOwner(ownerId).orElseThrow(MerchantNotFoundException::new);
        ensureDefaults(merchant.id());
        return listForMerchant(merchant.id());
    }

    @Transactional
    public List<Requirement> listForAdmin(UUID merchantId) {
        requireMerchant(merchantId);
        ensureDefaults(merchantId);
        return listForMerchant(merchantId);
    }

    @Transactional
    public Requirement uploadOwn(UUID ownerId, UUID requirementId, MerchantDocumentUploadRequest request) {
        Merchant merchant = merchants.findByOwner(ownerId).orElseThrow(MerchantNotFoundException::new);
        RequirementRow requirement = findRequirement(merchant.id(), requirementId);
        if ("ACCEPTED".equals(requirement.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This document has already been accepted.");
        }

        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(request.contentBase64());
        } catch (IllegalArgumentException invalidBase64) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file is not valid base64.");
        }
        if (bytes.length == 0 || bytes.length > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Files must be between 1 byte and 10 MB.");
        }

        String contentType = request.contentType().trim().toLowerCase(Locale.ROOT);
        if (!validFile(contentType, bytes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only valid PDF, JPEG and PNG documents are accepted.");
        }
        String fileName = safeFileName(request.fileName());
        Instant now = clock.instant();

        jdbc.sql("""
                INSERT INTO merchant.document_submissions
                    (id, requirement_id, file_name, content_type, file_size, file_data, uploaded_by, uploaded_at)
                VALUES (:id, :requirement, :name, :type, :size, :data, :owner, :uploadedAt)
                """)
                .param("id", UUID.randomUUID())
                .param("requirement", requirementId)
                .param("name", fileName)
                .param("type", contentType)
                .param("size", bytes.length)
                .param("data", bytes)
                .param("owner", ownerId)
                .param("uploadedAt", dbTime(now))
                .update();

        jdbc.sql("""
                UPDATE merchant.document_requirements
                SET status='SUBMITTED', request_message=NULL, due_at=NULL,
                    reviewed_by=NULL, reviewed_at=NULL, updated_at=:now
                WHERE id=:id AND merchant_id=:merchant
                """)
                .param("now", dbTime(now)).param("id", requirementId).param("merchant", merchant.id()).update();

        audit.append(ownerId, "MERCHANT_DOCUMENT_UPLOADED", "MERCHANT", merchant.id().toString(),
                requirement.title() + " · " + fileName, "SUCCESS");
        return findRequirementView(merchant.id(), requirementId);
    }

    @Transactional
    public Requirement requestAdditional(UUID adminId, UUID merchantId, MerchantDocumentRequest request) {
        requireMerchant(merchantId);
        String title = request.title().trim();
        String instructions = cleanOptional(request.instructions());
        jdbc.sql("DELETE FROM merchant.document_team_messages WHERE merchant_id=:merchant").param("merchant", merchantId).update();
        UUID id = UUID.randomUUID();
        String code = "CUSTOM_" + id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
        Instant now = clock.instant();

        jdbc.sql("""
                INSERT INTO merchant.document_requirements
                    (id, merchant_id, code, title, instructions, required, status,
                     request_message, due_at, requested_by, requested_at, created_at, updated_at)
                VALUES (:id, :merchant, :code, :title, :instructions, :required, 'REQUESTED',
                        :message, :dueAt, :admin, :now, :now, :now)
                """)
                .param("id", id).param("merchant", merchantId).param("code", code).param("title", title)
                .param("instructions", instructions).param("required", request.required())
                .param("message", instructions).param("dueAt", dbTime(request.dueAt()), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param("admin", adminId).param("now", dbTime(now)).update();

        audit.append(adminId, "MERCHANT_DOCUMENT_REQUESTED", "MERCHANT", merchantId.toString(), title, "SUCCESS");
        return findRequirementView(merchantId, id);
    }

    @Transactional
    public TeamMessage publishTeamMessage(UUID adminId, UUID merchantId, String message) {
        requireMerchant(merchantId);
        String clean = cleanOptional(message);
        if (clean == null || clean.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A team message between 1 and 2000 characters is required.");
        }
        Instant now = clock.instant();
        jdbc.sql("""
                INSERT INTO merchant.document_team_messages
                    (id, merchant_id, message, author_first_name, created_by, created_at)
                SELECT :id, :merchant, :message,
                       LEFT(COALESCE(NULLIF(split_part(trim(u.full_name), ' ', 1), ''), 'L’équipe KULHA!'), 80),
                       :admin, :now
                FROM identity.users u
                WHERE u.id=:admin
                ON CONFLICT (merchant_id) DO UPDATE
                SET message=EXCLUDED.message, author_first_name=EXCLUDED.author_first_name,
                    created_by=EXCLUDED.created_by, created_at=EXCLUDED.created_at
                """)
                .param("id", UUID.randomUUID()).param("merchant", merchantId).param("message", clean)
                .param("admin", adminId).param("now", dbTime(now)).update();
        audit.append(adminId, "MERCHANT_DOCUMENT_TEAM_MESSAGE_PUBLISHED", "MERCHANT", merchantId.toString(), "Shared document-review message published", "SUCCESS");
        return latestTeamMessage(merchantId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The team message could not be saved."));
    }

    @Transactional(readOnly = true)
    public java.util.Optional<TeamMessage> latestTeamMessageForOwner(UUID ownerId) {
        Merchant merchant = merchants.findByOwner(ownerId).orElseThrow(MerchantNotFoundException::new);
        return latestTeamMessage(merchant.id());
    }

    @Transactional(readOnly = true)
    public java.util.Optional<TeamMessage> latestTeamMessage(UUID merchantId) {
        requireMerchant(merchantId);
        return jdbc.sql("""
                SELECT message, author_first_name, created_at
                FROM merchant.document_team_messages
                WHERE merchant_id=:merchant
                """)
                .param("merchant", merchantId)
                .query((rs, row) -> new TeamMessage(rs.getString("message"), rs.getString("author_first_name"),
                        instant(rs.getObject("created_at", OffsetDateTime.class))))
                .optional();
    }

    @Transactional
    public Requirement review(UUID adminId, UUID merchantId, UUID requirementId, MerchantDocumentReviewRequest request) {
        RequirementRow requirement = findRequirement(merchantId, requirementId);
        Instant now = clock.instant();

        if (request.action() == MerchantDocumentReviewRequest.Action.ACCEPT) {
            if (!"SUBMITTED".equals(requirement.status())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Upload the requested document before accepting it.");
            }
            jdbc.sql("""
                    UPDATE merchant.document_requirements
                    SET status='ACCEPTED', request_message=NULL, due_at=NULL,
                        reviewed_by=:admin, reviewed_at=:now, updated_at=:now
                    WHERE id=:id AND merchant_id=:merchant
                    """)
                    .param("admin", adminId).param("now", dbTime(now))
                    .param("id", requirementId).param("merchant", merchantId).update();
            audit.append(adminId, "MERCHANT_DOCUMENT_ACCEPTED", "MERCHANT", merchantId.toString(),
                    requirement.title(), "SUCCESS");
        } else {
            jdbc.sql("DELETE FROM merchant.document_team_messages WHERE merchant_id=:merchant").param("merchant", merchantId).update();
            String note = cleanOptional(request.note());
            if (note == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A replacement instruction is required.");
            }
            jdbc.sql("""
                    UPDATE merchant.document_requirements
                    SET status='REQUESTED', request_message=:message, due_at=:dueAt,
                        requested_by=:admin, requested_at=:now,
                        reviewed_by=NULL, reviewed_at=NULL, updated_at=:now
                    WHERE id=:id AND merchant_id=:merchant
                    """)
                    .param("message", note).param("dueAt", dbTime(request.dueAt()), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                    .param("admin", adminId).param("now", dbTime(now))
                    .param("id", requirementId).param("merchant", merchantId).update();
            audit.append(adminId, "MERCHANT_DOCUMENT_REUPLOAD_REQUESTED", "MERCHANT", merchantId.toString(),
                    requirement.title() + " · " + note, "SUCCESS");
        }
        return findRequirementView(merchantId, requirementId);
    }

    @Transactional
    public void initializeForMerchant(UUID merchantId) {
        requireMerchant(merchantId);
        ensureDefaults(merchantId);
    }

    @Transactional
    public boolean allRequiredAccepted(UUID merchantId) {
        requireMerchant(merchantId);
        ensureDefaults(merchantId);
        Long outstanding = jdbc.sql("""
                SELECT count(*) FROM merchant.document_requirements
                WHERE merchant_id=:merchant AND required=TRUE AND status <> 'ACCEPTED'
                """).param("merchant", merchantId).query(Long.class).single();
        return outstanding == 0;
    }

    @Transactional(readOnly = true)
    public DocumentFile latestFile(UUID merchantId, UUID requirementId) {
        RequirementRow requirement = findRequirement(merchantId, requirementId);
        return jdbc.sql("""
                SELECT s.file_name, s.content_type, s.file_data
                FROM merchant.document_submissions s
                WHERE s.requirement_id=:requirement
                ORDER BY s.uploaded_at DESC, s.id DESC
                LIMIT 1
                """)
                .param("requirement", requirement.id())
                .query((rs, row) -> new DocumentFile(rs.getString("file_name"), rs.getString("content_type"), rs.getBytes("file_data")))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No document has been uploaded yet."));
    }

    private List<Requirement> listForMerchant(UUID merchantId) {
        return jdbc.sql("""
                SELECT r.id, r.code, r.title, r.instructions, r.required, r.status, r.request_message,
                       r.due_at, r.requested_at, r.reviewed_at,
                       s.uploaded_at, s.file_name, s.content_type, s.file_size
                FROM merchant.document_requirements r
                LEFT JOIN LATERAL (
                    SELECT uploaded_at, file_name, content_type, file_size
                    FROM merchant.document_submissions
                    WHERE requirement_id=r.id
                    ORDER BY uploaded_at DESC, id DESC
                    LIMIT 1
                ) s ON TRUE
                WHERE r.merchant_id=:merchant
                ORDER BY r.required DESC, r.created_at, r.id
                """)
                .param("merchant", merchantId)
                .query((rs, row) -> new Requirement(
                        rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("title"),
                        rs.getString("instructions"), rs.getBoolean("required"), rs.getString("status"),
                        rs.getString("request_message"), instant(rs.getObject("due_at", OffsetDateTime.class)),
                        instant(rs.getObject("requested_at", OffsetDateTime.class)),
                        instant(rs.getObject("uploaded_at", OffsetDateTime.class)),
                        instant(rs.getObject("reviewed_at", OffsetDateTime.class)),
                        rs.getString("file_name"), rs.getString("content_type"),
                        (Long) rs.getObject("file_size")))
                .list();
    }

    private Requirement findRequirementView(UUID merchantId, UUID requirementId) {
        return listForMerchant(merchantId).stream().filter(item -> item.id().equals(requirementId))
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document request not found."));
    }

    private RequirementRow findRequirement(UUID merchantId, UUID requirementId) {
        return jdbc.sql("""
                SELECT id, title, status, required
                FROM merchant.document_requirements
                WHERE id=:id AND merchant_id=:merchant
                """)
                .param("id", requirementId).param("merchant", merchantId)
                .query((rs, row) -> new RequirementRow(rs.getObject("id", UUID.class),
                        rs.getString("title"), rs.getString("status"), rs.getBoolean("required")))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document request not found."));
    }

    private void ensureDefaults(UUID merchantId) {
        // Document requests are created only by the KULHA! review team.
        // An empty list is a real state: no document has been requested.
    }

    private Merchant requireMerchant(UUID merchantId) {
        return merchants.findById(merchantId).orElseThrow(MerchantNotFoundException::new);
    }

    private static String safeFileName(String fileName) {
        String clean = fileName.replaceAll("[\\\\/\\r\\n\\p{Cntrl}]", "_").trim();
        if (clean.isBlank()) clean = "document";
        return clean.length() > 180 ? clean.substring(clean.length() - 180) : clean;
    }

    private static boolean validFile(String contentType, byte[] bytes) {
        return switch (contentType) {
            case "application/pdf" -> bytes.length >= 5 && bytes[0] == '%' && bytes[1] == 'P'
                    && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-';
            case "image/png" -> bytes.length >= 8 && (bytes[0] & 0xff) == 0x89
                    && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    && bytes[4] == 0x0d && bytes[5] == 0x0a && bytes[6] == 0x1a && bytes[7] == 0x0a;
            case "image/jpeg" -> bytes.length >= 3 && (bytes[0] & 0xff) == 0xff
                    && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
            default -> false;
        };
    }

    private static String cleanOptional(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }

    private static OffsetDateTime dbTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }

    private record RequirementRow(UUID id, String title, String status, boolean required) { }

    public record Requirement(
            UUID id,
            String code,
            String title,
            String instructions,
            boolean required,
            String status,
            String requestMessage,
            Instant dueAt,
            Instant requestedAt,
            Instant uploadedAt,
            Instant reviewedAt,
            String fileName,
            String contentType,
            Long fileSize) { }

    public record DocumentFile(String fileName, String contentType, byte[] bytes) { }

    public record TeamMessage(String message, String authorFirstName, Instant createdAt) { }
}
