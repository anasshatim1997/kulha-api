# Merchant document verification

## Encrypted storage

Document uploads are limited to 10 MiB by default. The API validates JPEG, PNG and PDF file signatures, sanitizes the submitted filename, stores files outside the public web root, applies owner-only POSIX permissions where supported, and encrypts file contents with AES-256-GCM before writing them to disk.

Generate a dedicated 32-byte key:

```sh
openssl rand -base64 32
```

Set the resulting value as `KULHA_DOCUMENTS_ENCRYPTION_KEY_BASE64` in the API secret manager. Do not commit the key, put it in application.yml, or reuse the JWT signing key. Every API replica that reads the same document volume must receive the same key. Back up the key separately from the document volume; losing it makes stored documents unrecoverable.

Set `KULHA_DOCUMENT_STORAGE_PATH` to a persistent private volume. Do not expose this directory through a web server or static-file handler. The default path is `./private-documents`.

The upload limits can be tuned with `KULHA_DOCUMENT_MAX_BYTES`, `KULHA_DOCUMENT_MAX_FILE_SIZE` and `KULHA_DOCUMENT_MAX_REQUEST_SIZE`.

Uploads fail closed when the encryption key is not configured. Existing files written by earlier unencrypted draft builds are not compatible with the encrypted reader and must be securely migrated or deleted before deploying this version.

## Access control

Merchants can list their own requests and submit documents only against requests belonging to their merchant account. Admin-only endpoints list dossier metadata, retrieve a document through the authenticated API, and record review decisions. Document retrieval is audited. The browser never receives a storage path or direct public file URL.

## OCR and malware scanning

A Tesseract OCR provider is included for JPEG, PNG and the first two pages of PDF files. It recognizes Arabic and French by default and returns extracted text for manual admin review. It is disabled by default. To enable it, install Tesseract with the `ara` and `fra` language packs and Poppler utilities (`pdftoppm`) in the API runtime, then set `KULHA_DOCUMENT_OCR_ENABLED=true`. Configure the executable paths and language packs with `KULHA_TESSERACT_COMMAND`, `KULHA_PDF_TO_IMAGE_COMMAND` and `KULHA_OCR_LANGUAGES`. If the binaries or language data are unavailable, the provider reports `FAILED` and the document remains available for manual review. Do not treat OCR output as a verification decision.

A malware-scanning integration is not included in this change. Before accepting untrusted documents in production, connect an antivirus or content-disarm-and-reconstruction scanner and make successful scanning a prerequisite for OCR and admin access. Keep the service behind authenticated endpoints and enforce the same retention policy as the merchant verification process.
