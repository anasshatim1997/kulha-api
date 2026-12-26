# Sprint 7 — Merchant bulk-offer CSV import (API)

Tracking issue: #25
Companion web issue: kulha-web#37

## Delivery contract

Implement this as an extension of the existing offer module. Do not introduce a new service or bypass OfferApplicationService, merchant approval checks, offer limits, audit events, or offer indexing events.

### Proposed workflow

1. Authenticated merchant uploads a bounded CSV to preview.
2. API parses and validates the complete file without writes and returns a preview token, expiry, row count, and row-level field errors.
3. Merchant confirms the preview using the token and an idempotency key.
4. API revalidates the preview against current merchant and offer constraints, creates eligible rows, and returns deterministic row-level outcomes.

### Contract decisions to lock during implementation

- Use a strict documented header set and UTF-8 CSV parsing; reject malformed input, duplicate headers, unsupported columns, and files beyond configured byte/row limits.
- Merchant identity comes only from the authenticated principal. The CSV cannot set merchant, status, available stock, or reserved quantity.
- Prices use integer MAD minor units, consistent with OfferRequest.
- Preview tokens are opaque, short-lived, bound to the merchant and content digest, and cannot be reused by another merchant.
- Commit is idempotent. Define and test partial-success semantics explicitly; retries must return the original result, not create another batch.
- Revalidate at commit because approval, active-offer count, and time windows can change after preview.
- Keep row processing bounded and preserve existing per-offer audit and indexing behavior.

## Workstreams

- [ ] API contract and OpenAPI schema
- [ ] CSV parser and row validation
- [ ] Preview token storage/expiry and merchant binding
- [ ] Idempotent commit and row result model
- [ ] Authorization, size/row limits, and abuse controls
- [ ] Integration tests and regression coverage
- [ ] Operational configuration and documentation

## Release gate
Preview is side-effect free; unauthorized and unapproved merchants are rejected; malformed and oversized files are bounded; duplicate commit requests cannot duplicate offers; existing offer workflows and CI remain green.
