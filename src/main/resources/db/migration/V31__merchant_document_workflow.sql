CREATE TABLE merchant.document_requirements (
    id              uuid PRIMARY KEY,
    merchant_id     uuid NOT NULL REFERENCES merchant.merchants(id) ON DELETE CASCADE,
    code            varchar(50) NOT NULL,
    title           varchar(120) NOT NULL,
    instructions    varchar(1000),
    required        boolean NOT NULL DEFAULT true,
    status          varchar(20) NOT NULL DEFAULT 'REQUESTED',
    request_message varchar(1000),
    due_at          timestamptz,
    requested_by    uuid,
    requested_at    timestamptz NOT NULL DEFAULT now(),
    reviewed_by     uuid,
    reviewed_at     timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ux_merchant_document_requirement_code UNIQUE (merchant_id, code),
    CONSTRAINT ck_merchant_document_requirement_status
        CHECK (status IN ('REQUESTED', 'SUBMITTED', 'ACCEPTED'))
);

CREATE INDEX ix_merchant_document_requirements_merchant
    ON merchant.document_requirements (merchant_id, required DESC, created_at);

CREATE TABLE merchant.document_submissions (
    id              uuid PRIMARY KEY,
    requirement_id  uuid NOT NULL REFERENCES merchant.document_requirements(id) ON DELETE CASCADE,
    file_name       varchar(180) NOT NULL,
    content_type    varchar(80) NOT NULL,
    file_size       bigint NOT NULL,
    file_data       bytea NOT NULL,
    uploaded_by     uuid NOT NULL,
    uploaded_at     timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_merchant_document_submissions_latest
    ON merchant.document_submissions (requirement_id, uploaded_at DESC, id DESC);
