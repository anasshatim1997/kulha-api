package ma.kulha.merchant.verification;

import tools.jackson.databind.ObjectMapper;
import ma.kulha.admin.application.AuditApi;
import java.io.IOException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class JdbcDocumentVerificationApi implements DocumentVerificationApi {
    private final JdbcClient jdbc;
    private final DocumentVerificationService storage;
    private final OcrProvider ocr;
    private final ObjectMapper mapper;
    private final AuditApi audit;
    private final DocumentScanner scanner;

    JdbcDocumentVerificationApi(JdbcClient jdbc, DocumentVerificationService storage, OcrProvider ocr, ObjectMapper mapper, AuditApi audit, DocumentScanner scanner) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.ocr = ocr;
        this.mapper = mapper;
        this.audit = audit;
        this.scanner = scanner;
    }

    @Override
    @Transactional
    public DocumentVerificationDtos.DocumentRequestView request(UUID adminId, UUID merchantId, DocumentVerificationDtos.RequestDocumentRequest request) {
        if (jdbc.sql("SELECT id FROM merchant.merchants WHERE id=:id").param("id", merchantId).query(UUID.class).optional().isEmpty()) throw new IllegalArgumentException("Merchant not found");
        var existing = jdbc.sql("SELECT id,merchant_id,document_type,description,due_at,status,created_at FROM merchant.merchant_document_requests WHERE merchant_id=:merchant AND document_type=:type AND status IN ('REQUESTED','SUBMITTED','VERIFIED','REUPLOAD_REQUIRED') ORDER BY created_at DESC LIMIT 1")
            .param("merchant", merchantId).param("type", request.documentType())
            .query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant()))
            .optional();
        if (existing.isPresent()) return existing.get();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        var inserted = jdbc.sql("INSERT INTO merchant.merchant_document_requests(id,merchant_id,document_type,description,due_at,status,requested_by,created_at,updated_at) VALUES(:id,:merchant,:type,:description,:due,'REQUESTED',:admin,:now,:now) ON CONFLICT (merchant_id,document_type) WHERE status IN ('REQUESTED','SUBMITTED','VERIFIED','REUPLOAD_REQUIRED') DO NOTHING RETURNING id,merchant_id,document_type,description,due_at,status,created_at")
            .param("id",id).param("merchant",merchantId).param("type",request.documentType()).param("description",request.description()).param("due",toDb(request.dueAt()),Types.TIMESTAMP_WITH_TIMEZONE).param("admin",adminId).param("now",toDb(now),Types.TIMESTAMP_WITH_TIMEZONE)
            .query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant())).optional();
        if (inserted.isPresent()) {
            audit.append(adminId, "MERCHANT_DOCUMENT_REQUESTED", "MERCHANT", merchantId.toString(), null, "SUCCESS");
            return inserted.get();
        }
        return jdbc.sql("SELECT id,merchant_id,document_type,description,due_at,status,created_at FROM merchant.merchant_document_requests WHERE merchant_id=:merchant AND document_type=:type AND status IN ('REQUESTED','SUBMITTED','VERIFIED','REUPLOAD_REQUIRED') ORDER BY created_at DESC LIMIT 1")
            .param("merchant", merchantId).param("type", request.documentType()).query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant())).single();
    }

    @Override
    public List<DocumentVerificationDtos.DocumentRequestView> adminRequests(UUID merchantId) {
        if (jdbc.sql("SELECT id FROM merchant.merchants WHERE id=:id").param("id", merchantId).query(UUID.class).optional().isEmpty()) throw new IllegalArgumentException("Merchant not found");
        return jdbc.sql("SELECT id,merchant_id,document_type,description,due_at,status,created_at FROM merchant.merchant_document_requests WHERE merchant_id=:merchant ORDER BY created_at DESC")
            .param("merchant", merchantId)
            .query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant()))
            .list();
    }

    @Override
    @Transactional
    public DocumentVerificationDtos.DocumentRequestView requestOwn(UUID ownerId, DocumentVerificationDtos.RequestDocumentRequest request) {
        if (!"CNIE".equalsIgnoreCase(request.documentType().trim())) throw new IllegalArgumentException("Merchants can only create the initial CNIE request");
        UUID merchantId = merchantForOwner(ownerId);
        var existing = jdbc.sql("SELECT id,merchant_id,document_type,description,due_at,status,created_at FROM merchant.merchant_document_requests WHERE merchant_id=:merchant AND document_type='CNIE' AND status IN ('REQUESTED','SUBMITTED','VERIFIED','REUPLOAD_REQUIRED') ORDER BY created_at DESC LIMIT 1")
                .param("merchant", merchantId)
                .query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant()))
                .optional();
        if (existing.isPresent()) return existing.get();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        var inserted = jdbc.sql("INSERT INTO merchant.merchant_document_requests(id,merchant_id,document_type,description,due_at,status,requested_by,created_at,updated_at) VALUES(:id,:merchant,'CNIE',:description,NULL,'REQUESTED',:owner,:now,:now) ON CONFLICT (merchant_id,document_type) WHERE status IN ('REQUESTED','SUBMITTED','VERIFIED','REUPLOAD_REQUIRED') DO NOTHING RETURNING id,merchant_id,document_type,description,due_at,status,created_at")
                .param("id", id).param("merchant", merchantId).param("description", request.description()).param("owner", ownerId).param("now", toDb(now), Types.TIMESTAMP_WITH_TIMEZONE)
                .query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant())).optional();
        if (inserted.isPresent()) {
            audit.append(ownerId, "MERCHANT_DOCUMENT_REQUESTED", "MERCHANT", merchantId.toString(), null, "SUCCESS");
            return inserted.get();
        }
        return jdbc.sql("SELECT id,merchant_id,document_type,description,due_at,status,created_at FROM merchant.merchant_document_requests WHERE merchant_id=:merchant AND document_type='CNIE' AND status IN ('REQUESTED','SUBMITTED','VERIFIED','REUPLOAD_REQUIRED') ORDER BY created_at DESC LIMIT 1")
                .param("merchant", merchantId).query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant())).single();
    }

    @Override
    public List<DocumentVerificationDtos.DocumentRequestView> ownRequests(UUID ownerId) {
        UUID merchantId = merchantForOwner(ownerId);
        return jdbc.sql("SELECT id,merchant_id,document_type,description,due_at,status,created_at FROM (SELECT id,merchant_id,document_type,description,due_at,status,created_at,ROW_NUMBER() OVER (PARTITION BY document_type ORDER BY created_at DESC,id DESC) AS request_rank FROM merchant.merchant_document_requests WHERE merchant_id=:merchant) ranked WHERE request_rank=1 ORDER BY created_at DESC")
            .param("merchant",merchantId).query((rs,n)->new DocumentVerificationDtos.DocumentRequestView(rs.getObject("id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("document_type"),rs.getString("description"),rs.getTimestamp("due_at")==null?null:rs.getTimestamp("due_at").toInstant(),rs.getString("status"),rs.getTimestamp("created_at").toInstant())).list();
    }

    @Override
    @Transactional
    public DocumentVerificationDtos.DocumentView upload(UUID ownerId, UUID requestId, MultipartFile file) {
        UUID merchantId = merchantForOwner(ownerId);
        var request = jdbc.sql("SELECT merchant_id,status,document_type FROM merchant.merchant_document_requests WHERE id=:id")
                .param("id", requestId)
                .query((rs, n) -> new RequestInfo(rs.getObject("merchant_id", UUID.class), rs.getString("status"), rs.getString("document_type")))
                .optional().orElseThrow();
        if (!request.merchantId().equals(merchantId)) throw new IllegalArgumentException("Document request not found");
        if (!List.of("REQUESTED", "REUPLOAD_REQUIRED").contains(request.status())) throw new IllegalArgumentException("This request is not accepting uploads");
        DocumentVerificationService.StoredDocument stored = null;
        try {
            stored = storage.store(merchantId, file);
            var storedFile = stored;
            scanner.scan(file.getBytes());
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            try {
                                storage.delete(storedFile.storageKey());
                            } catch (IOException ignored) {
                            }
                        }
                    }
                });
            }
            Map<String, Object> extracted = ocr.extract(file.getBytes(), stored.contentType(), request.documentType());
            String ocrStatus = String.valueOf(extracted.getOrDefault("status", "NOT_CONFIGURED"));
            UUID id = stored.id();
            Instant now = Instant.now();
            jdbc.sql("INSERT INTO merchant.merchant_documents(id,request_id,merchant_id,storage_key,original_filename,content_type,size_bytes,status,ocr_status,ocr_payload,submitted_by,created_at,updated_at) VALUES(:id,:request,:merchant,:key,:name,:type,:size,'UPLOADED',:ocrStatus,CAST(:payload AS jsonb),:owner,:now,:now)")
                    .param("id", id).param("request", requestId).param("merchant", merchantId).param("key", stored.storageKey())
                    .param("name", stored.originalFilename()).param("type", stored.contentType()).param("size", stored.sizeBytes())
                    .param("ocrStatus", ocrStatus).param("payload", mapper.writeValueAsString(extracted))
                    .param("owner", ownerId).param("now", toDb(now), Types.TIMESTAMP_WITH_TIMEZONE).update();
            jdbc.sql("UPDATE merchant.merchant_document_requests SET status='SUBMITTED',updated_at=:now WHERE id=:id")
                    .param("now", toDb(now), Types.TIMESTAMP_WITH_TIMEZONE).param("id", requestId).update();
            audit.append(ownerId, "MERCHANT_DOCUMENT_UPLOADED", "MERCHANT_DOCUMENT", id.toString(), null, "SUCCESS");
            return new DocumentVerificationDtos.DocumentView(id, requestId, merchantId, stored.originalFilename(), stored.contentType(),
                    stored.sizeBytes(), "UPLOADED", ocrStatus, extracted, now);
        } catch (IOException e) {
            removeStoredFile(stored, e);
            throw new IllegalStateException("Unable to store document", e);
        } catch (RuntimeException e) {
            removeStoredFile(stored, e);
            throw e;
        }
    }

    private void removeStoredFile(DocumentVerificationService.StoredDocument stored, Exception failure) {
        if (stored == null) return;
        try {
            storage.delete(stored.storageKey());
        } catch (IOException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    @Override
    public List<DocumentVerificationDtos.DocumentView> adminDocuments(UUID merchantId) {
        return jdbc.sql("SELECT id,request_id,merchant_id,original_filename,content_type,size_bytes,status,ocr_status,ocr_payload,created_at FROM merchant.merchant_documents WHERE merchant_id=:merchant ORDER BY created_at DESC")
            .param("merchant",merchantId).query((rs,n)->new DocumentVerificationDtos.DocumentView(rs.getObject("id",UUID.class),rs.getObject("request_id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("original_filename"),rs.getString("content_type"),rs.getLong("size_bytes"),rs.getString("status"),rs.getString("ocr_status"),readPayload(rs.getString("ocr_payload")),rs.getTimestamp("created_at").toInstant())).list();
    }

    @Override
    @Transactional
    public DocumentVerificationDtos.DocumentView review(UUID adminId, UUID documentId, DocumentVerificationDtos.ReviewDocumentRequest request) {
        String decision=request.decision().trim().toUpperCase();
        if(!List.of("VERIFIED","REJECTED","REUPLOAD_REQUIRED").contains(decision)) throw new IllegalArgumentException("Invalid review decision");
        var document=jdbc.sql("SELECT id,request_id,merchant_id,status,ocr_status,original_filename,content_type,size_bytes,ocr_payload,created_at FROM merchant.merchant_documents WHERE id=:id")
            .param("id",documentId).query((rs,n)->new DocumentVerificationDtos.DocumentView(rs.getObject("id",UUID.class),rs.getObject("request_id",UUID.class),rs.getObject("merchant_id",UUID.class),rs.getString("original_filename"),rs.getString("content_type"),rs.getLong("size_bytes"),rs.getString("status"),rs.getString("ocr_status"),readPayload(rs.getString("ocr_payload")),rs.getTimestamp("created_at").toInstant())).optional().orElseThrow();
        if (!"UPLOADED".equals(document.status())) throw new IllegalArgumentException("Document has already been reviewed");
        Instant now=Instant.now();
        jdbc.sql("INSERT INTO merchant.merchant_document_reviews(id,document_id,reviewed_by,decision,reason,created_at) VALUES(:id,:doc,:admin,:decision,:reason,:now)").param("id",UUID.randomUUID()).param("doc",documentId).param("admin",adminId).param("decision",decision).param("reason",request.reason(),Types.VARCHAR).param("now",toDb(now),Types.TIMESTAMP_WITH_TIMEZONE).update();
        jdbc.sql("UPDATE merchant.merchant_documents SET status=:status,updated_at=:now WHERE id=:id").param("status",decision).param("now",toDb(now),Types.TIMESTAMP_WITH_TIMEZONE).param("id",documentId).update();
        jdbc.sql("UPDATE merchant.merchant_document_requests SET status=:status,updated_at=:now WHERE id=:id").param("status",decision.equals("REUPLOAD_REQUIRED")?"REUPLOAD_REQUIRED":decision).param("now",toDb(now),Types.TIMESTAMP_WITH_TIMEZONE).param("id",document.requestId()).update();
        audit.append(adminId, "MERCHANT_DOCUMENT_REVIEWED", "MERCHANT_DOCUMENT", documentId.toString(), request.reason(), decision);
        return new DocumentVerificationDtos.DocumentView(document.id(),document.requestId(),document.merchantId(),document.originalFilename(),document.contentType(),document.sizeBytes(),decision,document.ocrStatus(),document.ocrPayload(),document.createdAt());
    }

    @Override
    @Transactional
    public DocumentVerificationDtos.DocumentContent download(UUID adminId, UUID documentId) {
        var document = jdbc.sql("SELECT storage_key, original_filename, content_type FROM merchant.merchant_documents WHERE id=:id")
            .param("id", documentId)
            .query((rs, n) -> new StoredDocumentInfo(rs.getString("storage_key"), rs.getString("original_filename"), rs.getString("content_type")))
            .optional().orElseThrow();
        try {
            byte[] content = storage.read(document.storageKey());
            audit.append(adminId, "MERCHANT_DOCUMENT_ACCESSED", "MERCHANT_DOCUMENT", documentId.toString(), null, "SUCCESS");
            return new DocumentVerificationDtos.DocumentContent(content, document.contentType(), document.filename());
        } catch (IOException e) {
            audit.append(adminId, "MERCHANT_DOCUMENT_ACCESS_FAILED", "MERCHANT_DOCUMENT", documentId.toString(), null, "FAILURE");
            throw new IllegalStateException("Unable to read document", e);
        }
    }

    private record StoredDocumentInfo(String storageKey, String filename, String contentType) {}

    private Object readPayload(String payload) {
        if (payload == null || payload.isBlank()) return Map.of();
        try {
            return mapper.readValue(payload, Object.class);
        } catch (Exception e) {
            return Map.of("status", "UNAVAILABLE");
        }
    }

    private static OffsetDateTime toDb(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private UUID merchantForOwner(UUID ownerId) {
        return jdbc.sql("SELECT id FROM merchant.merchants WHERE owner_user_id=:owner").param("owner",ownerId).query(UUID.class).optional().orElseThrow();
    }
    private record RequestInfo(UUID merchantId,String status,String documentType) {}
}