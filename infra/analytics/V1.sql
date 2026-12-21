CREATE TABLE regions (
    id integer PRIMARY KEY,
    state text NOT NULL UNIQUE
);
CREATE TABLE customers (
    id integer PRIMARY KEY,
    display_name text NOT NULL,
    city text
);
CREATE TABLE categories (
    id integer PRIMARY KEY,
    name text NOT NULL UNIQUE
);
CREATE TABLE products (
    id integer PRIMARY KEY,
    category_id integer NOT NULL REFERENCES categories,
    name text NOT NULL
);
CREATE TABLE orders (
    id integer PRIMARY KEY,
    customer_id integer NOT NULL REFERENCES customers,
    region_id integer NOT NULL REFERENCES regions,
    placed_at timestamptz NOT NULL,
    status text NOT NULL CHECK (status IN ('completed','cancelled','pending'))
);
CREATE TABLE order_items (
    id integer PRIMARY KEY,
    order_id integer NOT NULL REFERENCES orders,
    product_id integer NOT NULL REFERENCES products,
    units integer NOT NULL CHECK (units > 0),
    unit_price numeric(12,2) NOT NULL CHECK (unit_price >= 0)
);
CREATE TABLE payments (
    id integer PRIMARY KEY,
    order_id integer NOT NULL REFERENCES orders,
    status text NOT NULL CHECK (status IN ('captured','failed')),
    amount numeric(12,2) NOT NULL CHECK (amount > 0)
);
CREATE TABLE returns (
    id integer PRIMARY KEY,
    item_id integer NOT NULL REFERENCES order_items,
    units integer NOT NULL CHECK (units > 0),
    status text NOT NULL CHECK (status IN ('settled','pending')),
    refund numeric(12,2) NOT NULL CHECK (refund >= 0)
);

COMMENT ON TABLE regions IS 'Indian shipping states';
COMMENT ON TABLE customers IS 'Synthetic shoppers';
COMMENT ON TABLE categories IS 'Product classification';
COMMENT ON TABLE products IS 'Catalog including unsold products';
COMMENT ON TABLE orders IS 'One purchase attempt per order';
COMMENT ON TABLE order_items IS 'Product lines at purchase';
COMMENT ON TABLE payments IS 'Payment attempts including split captures';
COMMENT ON TABLE returns IS 'Partial or full returns per order line';
COMMENT ON COLUMN orders.region_id IS 'Shipping region at purchase';
COMMENT ON COLUMN orders.placed_at IS 'Placement instant, business dates use Asia/Kolkata';
COMMENT ON COLUMN order_items.unit_price IS 'INR per unit at purchase';
COMMENT ON COLUMN payments.amount IS 'INR attempted in this payment';
COMMENT ON COLUMN returns.refund IS 'INR for all units in this return';

INSERT INTO regions (id,state) VALUES (1,'Maharashtra'),(2,'Karnataka');
INSERT INTO customers (id,display_name,city) VALUES
    (1,'Shopper A','Pune'),(2,'Shopper B',NULL),(3,'Shopper C','Bengaluru');
INSERT INTO categories (id,name) VALUES (1,'Home'),(2,'Books'),(3,'Clothing'),(4,'Sports');
INSERT INTO products (id,category_id,name) VALUES
    (1,1,'Mug'),(2,2,'Atlas'),(3,3,'Cap'),(4,1,'Lamp'),
    (5,1,'Vase'),(6,1,'Bowl'),(7,4,'Bat');

SET LOCAL TIME ZONE 'Asia/Kolkata';
-- Two matched six-month periods. IDs 1..6 and 7..12 run June through November.
INSERT INTO orders (id,customer_id,region_id,placed_at,status)
SELECT n, 1 + n % 2, 1,
       make_timestamptz(2025 + (n-1)/6, 6 + (n-1)%6, 1, 0, 0, 0, 'Asia/Kolkata'),
       'completed'
FROM generate_series(1,12) AS n;
INSERT INTO orders (id,customer_id,region_id,placed_at,status) VALUES
    (13,3,2,'2026-11-30 23:59:59','completed'),
    (14,1,1,'2026-11-30 23:59:59','cancelled'),
    (15,2,1,'2026-11-15 12:00','pending'),
    (16,1,1,'2026-05-31 23:59:59','completed');
INSERT INTO order_items (id,order_id,product_id,units,unit_price)
SELECT id,id,CASE id WHEN 7 THEN 4 WHEN 8 THEN 5 WHEN 9 THEN 6 ELSE 1 END,
       1, CASE WHEN id = 6 THEN 550 ELSE 100 END
FROM orders WHERE id <= 11;
INSERT INTO order_items (id,order_id,product_id,units,unit_price) VALUES
    (12,12,2,2,100),(13,12,3,2,140.50),(14,13,6,3,100),
    (15,14,7,1,300),(16,15,1,1,100),(17,16,1,1,100);
INSERT INTO payments (id,order_id,status,amount)
SELECT id,order_id,'captured',unit_price * units FROM order_items WHERE id <= 11;
INSERT INTO payments (id,order_id,status,amount) VALUES
    (12,12,'captured',200),(13,12,'captured',281),(14,12,'failed',481),
    (15,13,'captured',300),(16,14,'captured',300),(17,16,'captured',100);
INSERT INTO returns (id,item_id,units,status,refund) VALUES
    (1,12,1,'settled',100),(2,13,1,'settled',140.50),(3,12,1,'pending',100);
