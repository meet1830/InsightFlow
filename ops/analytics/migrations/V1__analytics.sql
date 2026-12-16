CREATE SCHEMA analytics;
SET LOCAL search_path = analytics;

CREATE TABLE regions (
    id integer PRIMARY KEY,
    state_name text UNIQUE NOT NULL
);
CREATE TABLE customers (
    id integer PRIMARY KEY,
    segment text NOT NULL
);
CREATE TABLE categories (
    id integer PRIMARY KEY,
    name text UNIQUE NOT NULL
);
CREATE TABLE products (
    id integer PRIMARY KEY,
    category_id integer NOT NULL REFERENCES categories,
    name text NOT NULL
);
CREATE TABLE orders (
    id integer PRIMARY KEY,
    customer_id integer NOT NULL REFERENCES customers,
    shipping_region_id integer NOT NULL REFERENCES regions,
    placed_at timestamptz NOT NULL,
    status text NOT NULL CHECK (status IN ('completed', 'cancelled'))
);
CREATE TABLE order_items (
    id integer PRIMARY KEY,
    order_id integer NOT NULL REFERENCES orders,
    product_id integer NOT NULL REFERENCES products,
    quantity integer NOT NULL CHECK (quantity > 0),
    unit_price numeric(12,2) NOT NULL CHECK (unit_price > 0)
);
CREATE TABLE payments (
    id integer PRIMARY KEY,
    order_id integer NOT NULL REFERENCES orders,
    amount numeric(12,2) NOT NULL CHECK (amount > 0),
    status text NOT NULL CHECK (status IN ('captured', 'failed'))
);
CREATE TABLE returns (
    id integer PRIMARY KEY,
    item_id integer NOT NULL REFERENCES order_items,
    quantity integer NOT NULL CHECK (quantity > 0),
    refund_amount numeric(12,2) NOT NULL CHECK (refund_amount > 0),
    status text NOT NULL CHECK (status IN ('settled', 'pending')),
    settled_at timestamptz,
    CHECK ((status = 'settled') = (settled_at IS NOT NULL))
);
