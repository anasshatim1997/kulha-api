WITH ranked_requests AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY merchant_id, document_type
               ORDER BY created_at DESC, id DESC
           ) AS request_rank
    FROM merchant.merchant_document_requests
    WHERE status IN ('REQUESTED', 'SUBMITTED', 'VERIFIED', 'REUPLOAD_REQUIRED')
)
UPDATE merchant.merchant_document_requests AS request
SET status = 'REJECTED',
    updated_at = NOW()
FROM ranked_requests
WHERE request.id = ranked_requests.id
  AND ranked_requests.request_rank > 1;

CREATE UNIQUE INDEX merchant_document_requests_one_active_type_idx
    ON merchant.merchant_document_requests(merchant_id, document_type)
    WHERE status IN ('REQUESTED', 'SUBMITTED', 'VERIFIED', 'REUPLOAD_REQUIRED');
