BEGIN;
SET LOCAL search_path = analytics;
SET LOCAL TIME ZONE 'Asia/Kolkata';
TRUNCATE returns, payments, order_items, orders, products, categories, customers, regions;

INSERT INTO regions (id, state_name)
VALUES
    (1, 'Maharashtra'),
    (2, 'Karnataka');

INSERT INTO customers (id, segment)
VALUES
    (1, 'Retail'),
    (2, 'Business');

INSERT INTO categories (id, name)
VALUES
    (1, 'Apparel'),
    (2, 'Books'),
    (3, 'Footwear'),
    (4, 'Home'),
    (5, 'Beauty'),
    (6, 'Sports'),
    (7, 'Electronics'),
    (8, 'Toys');

INSERT INTO products (id, category_id, name)
VALUES
    (11, 1, 'Shirt'),
    (12, 2, 'Atlas'),
    (13, 3, 'Sandals'),
    (14, 4, 'Cushion'),
    (15, 5, 'Soap'),
    (16, 6, 'Tennis ball'),
    (17, 7, 'Headphones'),
    (18, 8, 'Puzzle');

-- Explicit IST boundaries include June midnight and exclude December midnight.

INSERT INTO orders (id, customer_id, shipping_region_id, placed_at, status)
VALUES
    -- Split captures and two partial refunds.
    (1, 1, 1, '2026-06-01', 'completed'),
    (2, 2, 1, '2026-07-10', 'completed'),
    (3, 1, 1, '2026-08-10', 'completed'),
    (4, 2, 1, '2026-09-10', 'completed'),
    (5, 1, 1, '2026-10-10', 'completed'),
    (6, 2, 1, '2026-11-30 20:00', 'completed'),
    -- Fully refunded Karnataka order, followed by a cancelled order.
    (7, 1, 2, '2026-06-10', 'completed'),
    (8, 2, 1, '2026-06-15', 'cancelled'),
    (9, 1, 1, '2026-05-31 23:59:59', 'completed'),
    (10, 1, 1, '2026-12-01', 'completed');

INSERT INTO order_items (id, order_id, product_id, quantity, unit_price)
VALUES
    (1, 1, 11, 3, 200),
    (2, 1, 12, 1, 400),
    (3, 2, 13, 2, 500),
    (4, 3, 14, 4, 100),
    (5, 4, 15, 5, 50),
    (6, 5, 16, 5, 75),
    (7, 6, 17, 1, 999),
    (8, 6, 12, 2, 120.25),
    (9, 7, 17, 1, 999),
    (10, 8, 12, 1, 400),
    (11, 9, 12, 1, 350),
    (12, 10, 12, 1, 350);

INSERT INTO payments (id, order_id, amount, status)
VALUES
    (1, 1, 700, 'captured'),
    (2, 1, 300, 'captured'),
    (3, 2, 1000, 'captured'),
    (4, 3, 400, 'captured'),
    (5, 4, 250, 'captured'),
    (6, 5, 375, 'captured'),
    (7, 6, 1239.50, 'captured'),
    (8, 7, 999, 'captured'),
    (9, 8, 400, 'failed'),
    (10, 9, 350, 'captured'),
    (11, 10, 350, 'captured'),
    (12, 1, 1000, 'failed');

INSERT INTO returns (id, item_id, quantity, refund_amount, status, settled_at)
VALUES
    (1, 1, 1, 200, 'settled', '2026-07-02'),
    (2, 1, 1, 200, 'settled', '2026-07-03'),
    (3, 3, 1, 500, 'settled', '2026-07-15'),
    (4, 4, 1, 100, 'settled', '2026-08-15'),
    (5, 5, 1, 50, 'settled', '2026-09-15'),
    (6, 6, 1, 75, 'settled', '2026-10-15'),
    (7, 7, 1, 999, 'settled', '2026-11-30 23:59:59'),
    (8, 9, 1, 999, 'settled', '2026-06-15'),
    (9, 2, 1, 400, 'pending', NULL);

-- Prior June-November, one book order each month.

INSERT INTO orders (id, customer_id, shipping_region_id, placed_at, status)
SELECT 100 + m, 1, 1, make_date(2025, m, 15), 'completed'
FROM generate_series(6, 11) m;

INSERT INTO order_items (id, order_id, product_id, quantity, unit_price)
SELECT 100 + m, 100 + m, 12, 1, 50 * m
FROM generate_series(6, 11) m;

INSERT INTO payments (id, order_id, amount, status)
SELECT 100 + m, 100 + m, 50 * m, 'captured'
FROM generate_series(6, 11) m;
COMMIT;
