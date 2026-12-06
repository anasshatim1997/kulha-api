WITH ranked AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY reservation_id ORDER BY created_at DESC, id DESC) AS position
    FROM reservation.pickup_credentials
    WHERE used_at IS NULL
)
UPDATE reservation.pickup_credentials credentials
SET used_at = clock_timestamp()
FROM ranked
WHERE credentials.id = ranked.id
  AND ranked.position > 1;

CREATE UNIQUE INDEX ux_pickup_credentials_one_active_per_reservation
    ON reservation.pickup_credentials (reservation_id)
    WHERE used_at IS NULL;
