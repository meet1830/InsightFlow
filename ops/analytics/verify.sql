BEGIN;
SET LOCAL plpgsql.check_asserts = on;

CREATE TEMP VIEW invalid_items AS
SELECT i.id FROM order_items i JOIN returns r ON r.item_id = i.id
WHERE r.status = 'settled' GROUP BY i.id
HAVING sum(r.quantity) > i.quantity OR sum(r.refund_amount) > i.quantity * i.unit_price;

DO $$
BEGIN
    ASSERT (SELECT count(*) FROM orders) = 16;
    ASSERT NOT EXISTS (SELECT FROM invalid_items), 'excess returns';
    ASSERT NOT EXISTS (
        SELECT FROM orders o WHERE status = 'completed' AND
        (SELECT sum(amount) FROM payments WHERE order_id=o.id AND status='captured')
        IS DISTINCT FROM (SELECT sum(quantity*unit_price) FROM order_items WHERE order_id=o.id)
    ), 'capture mismatch';
    ASSERT (SELECT array_agg(to_char(month_start,'YYYY-MM') ORDER BY month_start)
        FROM comparison) = ARRAY['2025-06','2025-07','2025-08','2025-09','2025-10','2025-11',
                                 '2026-06','2026-07','2026-08','2026-09','2026-10','2026-11'];
    ASSERT (SELECT bool_and(order_count=1) AND array_agg(net_inr ORDER BY month_start)
        = ARRAY[300,350,400,450,500,550,600,500,300,200,300,240.50] FROM comparison),
        'monthly totals';
    ASSERT (SELECT net_inr=0 FROM monthly WHERE state_name='Karnataka' AND month_start='2026-06-01');
    ASSERT NOT EXISTS (SELECT FROM monthly WHERE state_name='Karnataka' AND month_start='2026-07-01');
    ASSERT (SELECT array_agg(name ORDER BY position)
        = ARRAY['Electronics','Apparel','Footwear','Home','Beauty']
        AND array_agg(return_pct ORDER BY position) = ARRAY[100,66.67,50,25,20] FROM ranking),
        'category ranking';
    -- Deliberately wrong fan-out must give double the correct June result.
    ASSERT (SELECT sum(p.amount-r.refund_amount) FROM payments p
        JOIN order_items i ON i.order_id=p.order_id JOIN returns r ON r.item_id=i.id
        WHERE p.order_id=1 AND p.status='captured' AND r.status='settled') = 1200;
    BEGIN
        INSERT INTO order_items VALUES (999,999,11,1,100);
        RAISE EXCEPTION 'orphan accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE order_items SET quantity=0 WHERE id=1;
        RAISE EXCEPTION 'zero quantity accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    INSERT INTO returns VALUES (999,1,2,400,'settled','2026-08-01 00:00+05:30');
    ASSERT EXISTS (SELECT FROM invalid_items WHERE id=1), 'missed excess returns';
END $$;
ROLLBACK;
