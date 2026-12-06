CREATE TABLE merchant.document_team_messages (
    id                uuid PRIMARY KEY,
    merchant_id       uuid NOT NULL UNIQUE REFERENCES merchant.merchants(id) ON DELETE CASCADE,
    message           varchar(2000) NOT NULL,
    author_first_name varchar(80) NOT NULL,
    created_by        uuid NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now()
);
