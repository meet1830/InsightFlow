SET search_path = analytics, pg_temp;

-- Snapshot at 2026-12-01 midnight IST. Keep each intermediate at its own grain.
CREATE TEMP VIEW cohort AS
SELECT o.id, r.state_name, (o.placed_at AT TIME ZONE 'Asia/Kolkata')::date AS sale_date
FROM orders o JOIN regions r ON r.id = o.shipping_region_id
WHERE o.status = 'completed' AND o.placed_at < '2026-12-01 00:00+05:30';

CREATE TEMP VIEW settled AS
SELECT item_id, sum(quantity) AS units, sum(refund_amount) AS refunded
FROM returns
WHERE status = 'settled' AND settled_at < '2026-12-01 00:00+05:30'
GROUP BY item_id;

CREATE TEMP VIEW monthly AS
WITH captures AS (
    SELECT order_id, sum(amount) AS paid FROM payments
    WHERE status = 'captured' GROUP BY order_id
), refunds AS (
    SELECT i.order_id, sum(s.refunded) AS refunded
    FROM order_items i JOIN settled s ON i.id = s.item_id GROUP BY i.order_id
)
SELECT c.state_name, date_trunc('month', c.sale_date::timestamp)::date AS month_start,
       count(*) AS order_count, sum(p.paid - coalesce(r.refunded,0)) AS net_inr
FROM cohort c JOIN captures p ON p.order_id = c.id
LEFT JOIN refunds r ON r.order_id = c.id
GROUP BY 1,2;

CREATE TEMP VIEW comparison AS
SELECT * FROM monthly WHERE state_name = 'Maharashtra'
AND ((month_start >= '2025-06-01' AND month_start < '2025-12-01')
  OR (month_start >= '2026-06-01' AND month_start < '2026-12-01'));

CREATE TEMP VIEW ranking AS
WITH rates AS (
    SELECT k.id, k.name, coalesce(sum(s.units),0) / sum(i.quantity) AS rate
    FROM cohort c JOIN order_items i ON i.order_id = c.id
    JOIN products p ON p.id = i.product_id JOIN categories k ON k.id = p.category_id
    LEFT JOIN settled s ON s.item_id = i.id
    WHERE c.state_name = 'Maharashtra' AND c.sale_date >= '2026-06-01'
    GROUP BY k.id, k.name
)
SELECT row_number() OVER (ORDER BY rate DESC, id) AS position,
       name, round(100 * rate,2) AS return_pct
FROM rates ORDER BY position LIMIT 5;

SELECT * FROM comparison ORDER BY month_start;
SELECT * FROM ranking ORDER BY position;
