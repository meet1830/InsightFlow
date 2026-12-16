SET search_path = analytics, pg_temp;

-- One row per completed order at the fixed midnight IST snapshot.
CREATE TEMP VIEW cohort AS
SELECT
    orders.id,
    regions.state_name,
    (orders.placed_at AT TIME ZONE 'Asia/Kolkata')::date AS sale_date
FROM orders
JOIN regions ON regions.id = orders.shipping_region_id
WHERE orders.status = 'completed'
  AND orders.placed_at < '2026-12-01 00:00+05:30';

-- Combine partial returns once per purchased line.
CREATE TEMP VIEW settled AS
SELECT
    item_id,
    sum(quantity) AS units,
    sum(refund_amount) AS refunded
FROM returns
WHERE status = 'settled'
  AND settled_at < '2026-12-01 00:00+05:30'
GROUP BY item_id;

-- Reduce both sides to one row per order before joining split payments to refunds.
CREATE TEMP VIEW monthly AS
WITH captures AS (
    SELECT order_id, sum(amount) AS paid
    FROM payments
    WHERE status = 'captured'
    GROUP BY order_id
), refunds AS (
    SELECT items.order_id, sum(settled.refunded) AS refunded
    FROM order_items AS items
    JOIN settled ON settled.item_id = items.id
    GROUP BY items.order_id
)
SELECT
    cohort.state_name,
    date_trunc('month', cohort.sale_date::timestamp)::date AS month_start,
    count(*) AS order_count,
    sum(captures.paid - coalesce(refunds.refunded, 0)) AS net_inr
FROM cohort
JOIN captures ON captures.order_id = cohort.id
LEFT JOIN refunds ON refunds.order_id = cohort.id
GROUP BY cohort.state_name, month_start;

CREATE TEMP VIEW comparison AS
SELECT state_name, month_start, order_count, net_inr
FROM monthly
WHERE state_name = 'Maharashtra'
  AND (
      (month_start >= '2025-06-01' AND month_start < '2025-12-01')
      OR (month_start >= '2026-06-01' AND month_start < '2026-12-01')
  );

-- Rank categories by unrounded unit return rate, breaking ties by category ID.
CREATE TEMP VIEW ranking AS
WITH rates AS (
    SELECT
        categories.id,
        categories.name,
        coalesce(sum(settled.units), 0) / sum(items.quantity) AS rate
    FROM cohort
    JOIN order_items AS items ON items.order_id = cohort.id
    JOIN products ON products.id = items.product_id
    JOIN categories ON categories.id = products.category_id
    LEFT JOIN settled ON settled.item_id = items.id
    WHERE cohort.state_name = 'Maharashtra'
      AND cohort.sale_date >= '2026-06-01'
    GROUP BY categories.id, categories.name
)
SELECT
    row_number() OVER (ORDER BY rate DESC, id) AS position,
    name,
    round(100 * rate, 2) AS return_pct
FROM rates
ORDER BY position
LIMIT 5;

SELECT * FROM comparison ORDER BY month_start;
SELECT * FROM ranking ORDER BY position;
