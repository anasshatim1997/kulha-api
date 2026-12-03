CREATE TABLE merchant.merchant_document_requests (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchant.merchants(id),
    document_type VARCHAR(80) NOT NULL,
    description TEXT NOT NULL,
    due_at TIMESTAMPTZ,
    status VARCHAR(30) NOT NULL DEFAULT 'REQUESTED',
    requested_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT merchant_document_requests_status_check CHECK (status IN ('REQUESTED', 'SUBMITTED', 'VERIFIED', 'REJECTED', 'REUPLOAD_REQUIRED')),
    CONSTRAINT merchant_document_requests_id_merchant_unique UNIQUE (id, merchant_id)
);
CREATE TABLE merchant.merchant_documents (
    id UUID PRIMARY KEY,
    request_id UUID NOT NULL,
    merchant_id UUID NOT NULL REFERENCES merchant.merchants(id),
    storage_key TEXT NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'UPLOADED',
    ocr_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    ocr_payload JSONB,
    submitted_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT merchant_documents_request_merchant_fk FOREIGN KEY (request_id, merchant_id) REFERENCES merchant.merchant_document_requests(id, merchant_id),
    CONSTRAINT merchant_documents_status_check CHECK (status IN ('UPLOADED', 'VERIFIED', 'REJECTED', 'REUPLOAD_REQUIRED')),
    CONSTRAINT merchant_documents_ocr_status_check CHECK (ocr_status IN ('PENDING', 'NOT_CONFIGURED', 'EXTRACTED', 'NO_TEXT', 'FAILED'))
);
CREATE TABLE merchant.merchant_document_reviews (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES merchant.merchant_documents(id),
    reviewed_by UUID NOT NULL,
    decision VARCHAR(30) NOT NULL,
    reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT merchant_document_reviews_decision_check CHECK (decision IN ('VERIFIED', 'REJECTED', 'REUPLOAD_REQUIRED'))
);
CREATE INDEX merchant_document_requests_merchant_idx ON merchant.merchant_document_requests(merchant_id, status);
CREATE INDEX merchant_documents_merchant_idx ON merchant.merchant_documents(merchant_id, created_at DESC);
CREATE INDEX merchant_documents_request_idx ON merchant.merchant_documents(request_id, created_at DESC);