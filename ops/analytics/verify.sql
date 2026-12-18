BEGIN;
SET LOCAL plpgsql.check_asserts = on;

CREATE TEMP TABLE expected_monthly AS
SELECT * FROM (VALUES
    (DATE '2025-06-01', 300.00),
    (DATE '2025-07-01', 350.00),
    (DATE '2025-08-01', 400.00),
    (DATE '2025-09-01', 450.00),
    (DATE '2025-10-01', 500.00),
    (DATE '2025-11-01', 550.00),
    (DATE '2026-06-01', 600.00),
    (DATE '2026-07-01', 500.00),
    (DATE '2026-08-01', 300.00),
    (DATE '2026-09-01', 200.00),
    (DATE '2026-10-01', 300.00),
    (DATE '2026-11-01', 240.50)
) AS expected(month_start, net_inr);

CREATE TEMP VIEW invalid_items AS
SELECT items.id
FROM order_items AS items
JOIN returns ON returns.item_id = items.id
WHERE returns.status = 'settled'
GROUP BY items.id
HAVING sum(returns.quantity) > items.quantity
    OR sum(returns.refund_amount) > items.quantity * items.unit_price;

DO $$
BEGIN
    ASSERT (SELECT count(*) FROM orders) = 16, 'Expected 16 synthetic orders';
    ASSERT NOT EXISTS (SELECT FROM invalid_items), 'Excess returns';
    ASSERT NOT EXISTS (
        SELECT FROM orders
        WHERE status = 'completed'
          AND (SELECT sum(amount) FROM payments
               WHERE order_id = orders.id AND status = 'captured')
              IS DISTINCT FROM
              (SELECT sum(quantity * unit_price) FROM order_items
               WHERE order_id = orders.id)
    ), 'Capture mismatch';

    ASSERT NOT EXISTS (SELECT FROM cohort WHERE id = 8), 'Cancelled order entered cohort';
    ASSERT NOT EXISTS (SELECT FROM cohort WHERE id = 10), 'December boundary included';
    ASSERT NOT EXISTS (
        (SELECT * FROM expected_monthly EXCEPT ALL SELECT month_start, net_inr FROM comparison)
        UNION ALL
        (SELECT month_start, net_inr FROM comparison EXCEPT ALL SELECT * FROM expected_monthly)
    ), 'Unexpected monthly totals';
    ASSERT (SELECT bool_and(order_count = 1) FROM comparison), 'Expected one order per month';
    ASSERT (SELECT net_inr = 0 FROM monthly
            WHERE state_name = 'Karnataka' AND month_start = '2026-06-01'),
        'Fully refunded month should have zero revenue';
    ASSERT NOT EXISTS (SELECT FROM monthly
                       WHERE state_name = 'Karnataka' AND month_start = '2026-07-01'),
        'Empty month should have no rows';
    ASSERT (SELECT array_agg(name ORDER BY position)
                = ARRAY['Electronics', 'Apparel', 'Footwear', 'Home', 'Beauty']
            AND array_agg(return_pct ORDER BY position) = ARRAY[100, 66.67, 50, 25, 20]
            FROM ranking), 'Unexpected category ranking';

    -- Deliberately joining captures to refunds repeats both amounts.
    ASSERT (
        SELECT sum(payments.amount - returns.refund_amount)
        FROM payments
        JOIN order_items AS items ON items.order_id = payments.order_id
        JOIN returns ON returns.item_id = items.id
        WHERE payments.order_id = 1
          AND payments.status = 'captured'
          AND returns.status = 'settled'
    ) = 1200, 'Fixture should expose double counting';

    BEGIN
        INSERT INTO order_items (id, order_id, product_id, quantity, unit_price)
        VALUES (999, 999, 11, 1, 100);
        RAISE EXCEPTION 'Orphan accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE order_items SET quantity = 0 WHERE id = 1;
        RAISE EXCEPTION 'Zero quantity accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    INSERT INTO returns (id, item_id, quantity, refund_amount, status, settled_at)
    VALUES (999, 1, 2, 400, 'settled', '2026-08-01 00:00+05:30');
    ASSERT EXISTS (SELECT FROM invalid_items WHERE id = 1), 'Missed excess returns';
END $$;
ROLLBACK;

DO $$
BEGIN
    ASSERT NOT has_database_privilege('analytics_reader', 'insightflow_app', 'CONNECT'),
        'Analytics reader can connect to application history';
    ASSERT NOT has_database_privilege('insightflow_writer', 'analytics', 'CONNECT'),
        'Application writer can connect to the analytics source';
END $$;
