package ma.kulha.merchant.verification;
import java.util.List;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;
public interface DocumentVerificationApi {
    DocumentVerificationDtos.DocumentRequestView request(UUID adminId, UUID merchantId, DocumentVerificationDtos.RequestDocumentRequest request);
    List<DocumentVerificationDtos.DocumentRequestView> adminRequests(UUID merchantId);
    List<DocumentVerificationDtos.DocumentRequestView> ownRequests(UUID ownerId);
    DocumentVerificationDtos.DocumentRequestView requestOwn(UUID ownerId, DocumentVerificationDtos.RequestDocumentRequest request);
    DocumentVerificationDtos.DocumentView upload(UUID ownerId, UUID requestId, MultipartFile file);
    List<DocumentVerificationDtos.DocumentView> adminDocuments(UUID merchantId);
    DocumentVerificationDtos.DocumentView review(UUID adminId, UUID documentId, DocumentVerificationDtos.ReviewDocumentRequest request);
    DocumentVerificationDtos.DocumentContent download(UUID adminId, UUID documentId);
}