-- Remove the unused global defaults introduced by V31. CNIE remains the
-- baseline; other documents are added only when an administrator requests them.
-- Preserve any document that already has a submission or has moved beyond REQUESTED.
DELETE FROM merchant.document_requirements r
WHERE r.code IN ('RC', 'ICE', 'PATENTE')
  AND r.requested_by IS NULL
  AND r.status = 'REQUESTED'
  AND NOT EXISTS (
      SELECT 1
      FROM merchant.document_submissions s
      WHERE s.requirement_id = r.id
  );
