-- Read-only cross-checks for the F027 guided questions. Run against V2 as analytics_reader.
BEGIN READ ONLY;
SET LOCAL TIME ZONE 'Asia/Kolkata';

-- Deduplicate orders before counting customer purchases.
WITH repeat_buyers AS (
  SELECT customer_id FROM orders WHERE status='completed' GROUP BY customer_id HAVING count(*)>=2
)
SELECT count(DISTINCT o.customer_id) AS repeat_buyers, sum(p.amount) AS captured
FROM orders o JOIN payments p ON p.order_id=o.id
WHERE o.status='completed' AND p.status='captured' AND o.customer_id IN (SELECT customer_id FROM repeat_buyers);

WITH volumes AS (
  SELECT product_id, sum(i.units) AS total,
         sum(i.units) FILTER (WHERE o.region_id=1) AS maharashtra
  FROM order_items i JOIN orders o ON o.id=i.order_id
  WHERE o.status='completed' AND o.created_at>='2026-01-01' AND o.created_at<'2027-01-01'
  GROUP BY product_id
), ranked AS (
  SELECT product_id,total,maharashtra,
         row_number() OVER (ORDER BY total DESC,product_id) AS overall_rank,
         row_number() OVER (ORDER BY maharashtra DESC NULLS LAST,product_id) AS state_rank
  FROM volumes
)
SELECT p.name, total, overall_rank, maharashtra, state_rank
FROM ranked JOIN products p ON p.id=product_id WHERE overall_rank<=5 OR state_rank<=5 ORDER BY overall_rank;

SELECT to_char(created_at,'YYYY-MM') AS month, count(*) AS placed,
       count(*) FILTER (WHERE status='completed') AS completed
FROM orders WHERE extract(month FROM created_at) BETWEEN 6 AND 11
GROUP BY 1 ORDER BY 1;

-- Reconstruct collected value from discounted lines independently of payment rows.
WITH orders_by_month AS (
  SELECT o.id,o.region_id,to_char(o.created_at,'YYYY-MM') AS month,
         sum(i.units*i.unit_price-i.discount_amount) AS paid,
         coalesce(sum(r.refund) FILTER (WHERE r.status='settled'),0) AS refunded
  FROM orders o JOIN order_items i ON i.order_id=o.id LEFT JOIN returns r ON r.item_id=i.id
  WHERE o.status='completed' AND extract(month FROM o.created_at)=11 AND o.region_id IN (1,2)
  GROUP BY o.id
)
SELECT g.state,m.month,count(*) AS orders,sum(m.paid) AS collected,sum(m.refunded) AS refunded,
       sum(m.paid-m.refunded) AS net,round(avg(m.paid-m.refunded),2) AS average
FROM orders_by_month m JOIN regions g ON g.id=m.region_id GROUP BY 1,2 ORDER BY 1,2;

SELECT id,created_at FROM returns ORDER BY created_at DESC,id DESC LIMIT 5;
COMMIT;
