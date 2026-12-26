WITH expired_inventory AS (
    SELECT offer_id, SUM(quantity)::integer AS quantity_to_release
    FROM reservation.reservations
    WHERE status = 'EXPIRED'
    GROUP BY offer_id
)
UPDATE offer.offers offers
SET quantity_reserved = offers.quantity_reserved - expired_inventory.quantity_to_release,
    updated_at = clock_timestamp()
FROM expired_inventory
WHERE offers.id = expired_inventory.offer_id;

UPDATE reservation.pickup_credentials credentials
SET used_at = clock_timestamp()
FROM reservation.reservations reservations
WHERE credentials.reservation_id = reservations.id
  AND reservations.status = 'EXPIRED'
  AND credentials.used_at IS NULL;
