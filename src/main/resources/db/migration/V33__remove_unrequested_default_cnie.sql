-- CNIE is a normal review-team request, not an automatic application requirement.
-- Keep any request that has an uploaded submission; remove only untouched,
-- unassigned default CNIE rows from existing merchants.
DELETE FROM merchant.document_requirements r
WHERE r.code = 'CNIE'
  AND r.requested_by IS NULL
  AND r.status = 'REQUESTED'
  AND NOT EXISTS (
      SELECT 1
      FROM merchant.document_submissions s
      WHERE s.requirement_id = r.id
  );
