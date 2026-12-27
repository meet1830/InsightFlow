CREATE TABLE regions (
    id integer PRIMARY KEY,
    state text NOT NULL UNIQUE
);
CREATE TABLE customers (
    id integer PRIMARY KEY,
    display_name text NOT NULL,
    city text,
    region_id integer NOT NULL REFERENCES regions,
    created_at timestamptz NOT NULL
);
CREATE TABLE categories (
    id integer PRIMARY KEY,
    name text NOT NULL UNIQUE
);
CREATE TABLE products (
    id integer PRIMARY KEY,
    category_id integer NOT NULL REFERENCES categories,
    name text NOT NULL,
    list_price numeric(12,2) NOT NULL CHECK (list_price > 0),
    created_at timestamptz NOT NULL
);
CREATE TABLE orders (
    id integer PRIMARY KEY,
    customer_id integer NOT NULL REFERENCES customers,
    region_id integer NOT NULL REFERENCES regions,
    created_at timestamptz NOT NULL,
    delivered_at timestamptz CHECK (delivered_at >= created_at),
    status text NOT NULL CHECK (status IN ('completed','cancelled','pending'))
);
CREATE TABLE order_items (
    id integer PRIMARY KEY,
    order_id integer NOT NULL REFERENCES orders,
    product_id integer NOT NULL REFERENCES products,
    units integer NOT NULL CHECK (units > 0),
    unit_price numeric(12,2) NOT NULL CHECK (unit_price >= 0),
    discount_amount numeric(12,2) NOT NULL DEFAULT 0 CHECK (discount_amount BETWEEN 0 AND units*unit_price)
);
CREATE TABLE payments (
    id integer PRIMARY KEY,
    order_id integer NOT NULL REFERENCES orders,
    UNIQUE(order_id),
    created_at timestamptz NOT NULL,
    payment_method text NOT NULL CHECK (payment_method IN ('UPI','Credit card','Debit card','Cash on delivery','Net banking')),
    status text NOT NULL CHECK (status IN ('captured','failed')),
    amount numeric(12,2) NOT NULL CHECK (amount > 0)
);
CREATE TABLE returns (
    id integer PRIMARY KEY,
    item_id integer NOT NULL UNIQUE REFERENCES order_items,
    reason text NOT NULL,
    created_at timestamptz NOT NULL,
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
COMMENT ON TABLE payments IS 'At most one payment attempt per order';
COMMENT ON TABLE returns IS 'One row per item of a whole-order return. Count distinct orders for return counts.';
COMMENT ON COLUMN orders.region_id IS 'Shipping region at purchase';
COMMENT ON COLUMN orders.created_at IS 'Placement instant, business dates use Asia/Kolkata';
COMMENT ON COLUMN order_items.unit_price IS 'INR per unit at purchase';
COMMENT ON COLUMN payments.amount IS 'INR attempted in this payment';
COMMENT ON COLUMN returns.refund IS 'INR for all units in this return';

COMMENT ON COLUMN customers.region_id IS 'Home region, which may differ from shipping region';
COMMENT ON COLUMN customers.created_at IS 'Signup time';
COMMENT ON COLUMN products.created_at IS 'Catalog introduction';
COMMENT ON COLUMN products.list_price IS 'Current catalog price in INR';
COMMENT ON COLUMN orders.delivered_at IS 'Delivery time for completed orders only';
COMMENT ON COLUMN order_items.discount_amount IS 'Total INR discount on the entire line before payment';
COMMENT ON COLUMN payments.created_at IS 'Attempt time. Capture time is unavailable.';
COMMENT ON COLUMN returns.created_at IS 'Request time. Settlement time is unavailable.';

SET LOCAL TIME ZONE 'Asia/Kolkata';
-- Independent, reproducible draws across restarts and query plans.
CREATE FUNCTION pg_temp.draw(seed text, choices integer) RETURNS integer
LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT ('x'||left(md5(seed), 7))::bit(28)::integer % choices
$$;

CREATE TEMP TABLE markets ON COMMIT DROP AS
SELECT * FROM (VALUES
 (1,'Maharashtra',7000,ARRAY['Mumbai','Pune','Nagpur','Nashik']),
 (2,'Karnataka',5500,ARRAY['Bengaluru','Mysuru','Mangaluru']),
 (3,'Gujarat',4000,ARRAY['Ahmedabad','Surat','Vadodara']),
 (4,'Tamil Nadu',3500,ARRAY['Chennai','Coimbatore','Madurai']),
 (5,'Delhi',3000,ARRAY['New Delhi','Dwarka','Rohini']),
 (6,'Telangana',2000,ARRAY['Hyderabad','Warangal','Karimnagar'])
) AS m(region_id,state,volume,cities);
INSERT INTO regions (id,state) SELECT region_id,state FROM markets;
INSERT INTO categories (id,name) VALUES
 (1,'Electronics'),(2,'Clothing'),(3,'Footwear'),(4,'Home & Kitchen'),
 (5,'Books'),(6,'Beauty'),(7,'Sports'),(8,'Accessories');

-- Twelve core products per category, two launches and two unsold products.
INSERT INTO products (id,category_id,name,list_price,created_at)
SELECT (category_id-1)*12+n,category_id,names[n],prices[n], '2024-11-01'::date
FROM (VALUES
 (1,'Earbuds|Headphones|Smartwatch|Power bank|USB hub|Keyboard|Speaker|Mouse|Charger|Webcam|Desk lamp|HDMI cable',ARRAY[1499,2499,3999,999,899,1299,1699,599,699,1799,799,499]),
 (2,'Cotton tee|Polo shirt|Jeans|Hoodie|Kurta|Sari|Raincoat|Sweater|Shorts|Jacket|Joggers|Linen shirt',ARRAY[399,599,1299,999,799,1499,899,999,499,1799,799,1099]),
 (3,'Sneakers|Running shoes|Sandals|Loafers|Walking shoes|Boots|School shoes|Slippers|Trainers|Flats|Clogs|Hiking shoes',ARRAY[1299,1599,599,1199,999,2299,799,499,1499,699,799,2499]),
 (4,'Kettle|Mixer grinder|Skillet|Mug|Steel bottle|Lunch box|Casserole|Chopping board|Tea set|Saucepan|Cooker|Toaster',ARRAY[999,2499,799,299,599,499,699,399,999,599,1299,1199]),
 (5,'City stories|Python basics|Travel diary|Space atlas|SQL workbook|Garden guide|Poetry|First business|Short plays|Wildlife|Indian history|Bread making',ARRAY[299,499,249,599,399,349,199,499,249,449,399,299]),
 (6,'Face wash|Sunscreen|Moisturizer|Lip balm|Shampoo|Conditioner|Serum|Hand cream|Cleanser|Body lotion|Hair oil|Toner',ARRAY[249,449,399,149,349,349,599,199,349,299,249,299]),
 (7,'Cricket bat|Football|Yoga mat|Racket|Water flask|Dumbbell|Jump rope|Gym bag|Volleyball|Resistance band|Gloves|Helmet',ARRAY[1499,799,599,999,499,899,399,899,599,499,599,1299]),
 (8,'Backpack|Wallet|Sunglasses|Belt|Cap|Travel pouch|Scarf|Umbrella|Tote bag|Watch strap|Card holder|Laptop sleeve',ARRAY[1199,499,799,599,299,399,499,599,499,399,299,699])
) AS lines(category_id,catalog,prices)
CROSS JOIN LATERAL string_to_array(catalog,'|') AS list(names)
CROSS JOIN generate_series(1,12) AS n;
INSERT INTO products (id,category_id,name,list_price,created_at) VALUES
 (97,1,'Fitness band',1799,'2026-02-01'),(98,8,'Canvas sling',799,'2026-05-01'),
 (99,7,'Hockey stick',1299,'2026-09-01'),(100,5,'Mountain trails',349,'2026-10-01');

-- Reserve November completed-order cohorts for the comparison. Other months
-- receive a second October slot and, outside the two focus regions, November.
CREATE TEMP TABLE purchases ON COMMIT DROP AS
WITH slots AS (
 SELECT row_number() OVER (ORDER BY region_id,n)::int AS id, region_id,n,volume,
        CASE WHEN n <= volume*90/100 THEN 'completed'
             WHEN n <= volume*99/100 THEN 'cancelled' ELSE 'pending' END AS status
 FROM markets CROSS JOIN LATERAL generate_series(1,volume) n
), calendar AS (
 SELECT id,region_id,status,
   CASE WHEN status='pending' THEN 23
        WHEN region_id<=2 AND n<=300 THEN 23
        WHEN region_id=1 AND n<=700 OR region_id=2 AND n<=600 THEN 11
        WHEN region_id<=2 AND status='completed'
          THEN (ARRAY[0,1,2,3,4,5,6,7,8,9,10,10,12,13,14,15,16,17,18,19,20,21,22,22])[1+pg_temp.draw('month'||id,24)]
        ELSE (ARRAY[0,1,2,3,4,5,6,7,8,9,10,10,11,11,12,13,14,15,16,17,18,19,20,21,22,22,23,23])[1+pg_temp.draw('month'||id,28)]
   END AS m
 FROM slots
)
SELECT id,region_id,status,
 CASE WHEN status='pending' THEN timestamptz '2026-11-30 23:59' - CASE WHEN id IN (6943,6993) THEN 0 ELSE 1+pg_temp.draw('pending'||id,7199) END*interval '1 minute'
 ELSE timestamptz '2024-12-01' + make_interval(months=>m, days=>pg_temp.draw('day'||id,CASE WHEN m=23 THEN 21 ELSE 28 END), mins=>pg_temp.draw('time'||id,1440)) END AS placed,
 row_number() OVER (PARTITION BY region_id ORDER BY status='completed' DESC, md5('buyer'||id))::int AS seq
FROM calendar;

-- Assign 600 one-time and 1,200 repeat customers in proportion to region size.
-- Later orders favour a group of 320 frequent buyers.
CREATE TEMP TABLE buyers ON COMMIT DROP AS
WITH profiles AS (
 SELECT id,region_id,volume,cities,
   CASE WHEN id<=600 THEN 1 WHEN id<=920 THEN 2 WHEN id<=1800 THEN 3 ELSE 4 END AS segment
 FROM generate_series(1,2000) id JOIN markets ON
   (id-1)%50 BETWEEN (ARRAY[0,14,25,33,40,46])[region_id]
   AND (ARRAY[13,24,32,39,45,49])[region_id]
)
SELECT id,region_id,segment,
 row_number() OVER (PARTITION BY region_id ORDER BY id)::int AS pos,
 count(*) FILTER (WHERE segment=1) OVER (PARTITION BY region_id)::int AS singles,
 count(*) FILTER (WHERE segment=2) OVER (PARTITION BY region_id)::int AS frequent,
 count(*) FILTER (WHERE segment IN (2,3)) OVER (PARTITION BY region_id)::int AS repeats
FROM profiles;

CREATE TEMP TABLE baskets ON COMMIT DROP AS
SELECT p.id,p.region_id,p.status,p.placed,b.id AS customer_id,
 CASE WHEN p.status='completed' THEN p.placed + make_interval(days=>
   CASE WHEN p.region_id=3 AND p.placed >= '2026-09-01' AND p.placed < '2026-10-01' THEN 8 ELSE 1 END
   + pg_temp.draw('shipping'||p.id,4)) END AS delivered
FROM purchases p
JOIN (SELECT DISTINCT region_id,singles,frequent,repeats FROM buyers) sizes USING(region_id)
JOIN buyers b ON b.region_id=p.region_id AND b.pos =
 CASE WHEN seq<=sizes.singles THEN seq
      WHEN seq<=sizes.singles+2*sizes.repeats THEN sizes.singles+1+(seq-sizes.singles-1)%sizes.repeats
      ELSE sizes.singles+1+pg_temp.draw('repeat'||p.id,
          CASE WHEN pg_temp.draw('loyal'||p.id,100)<45 THEN sizes.frequent ELSE sizes.repeats END) END;

INSERT INTO customers (id,display_name,city,region_id,created_at)
SELECT b.id,
 (ARRAY['Anika','Ravi','Nisha','Aarav','Asha','Ishaan','Neha','Aditya','Meera','Kabir'])[1+pg_temp.draw('first'||b.id,10)] || ' ' ||
 (ARRAY['Patel','Shah','Singh','Rao','Das','Nair','Roy','Kumar','Bose','Gupta'])[1+pg_temp.draw('last'||b.id,10)],
 CASE WHEN b.id%83<>0 THEN m.cities[1+pg_temp.draw('city'||b.id,cardinality(m.cities))] END,
 m.region_id, coalesce(first_order,'2026-11-30') - make_interval(days=>1+pg_temp.draw('signup'||b.id,90))
FROM buyers b JOIN markets m ON m.region_id=CASE WHEN pg_temp.draw('away'||b.id,100)<6 THEN 1+b.region_id%6 ELSE b.region_id END
LEFT JOIN (SELECT customer_id,min(placed) first_order FROM baskets GROUP BY customer_id) t ON t.customer_id=b.id;

INSERT INTO orders (id,customer_id,region_id,created_at,status,delivered_at)
SELECT id,customer_id,region_id,placed,status,delivered FROM baskets;

-- Vary the basket mix by region and month. Some single-line purchases are
-- footwear, so sizing returns have an unambiguous attribution.
WITH lines AS (
 SELECT o.id AS order_id, o.id*4+n AS id, o.region_id, o.created_at, n,
        pg_temp.draw('mix'||o.id||'-'||n,100) AS mix,
        pg_temp.draw('style'||o.id,100)<9 AS shoes
 FROM orders o CROSS JOIN LATERAL generate_series(1,
    CASE WHEN pg_temp.draw('style'||o.id,100)<9 THEN 1 ELSE 1+pg_temp.draw('lines'||o.id,3) END) n
), choice AS (
 SELECT id,order_id,
 CASE WHEN shoes THEN 25+pg_temp.draw('shoe'||id,12)
      WHEN region_id=2 AND created_at>='2026-11-01' AND mix<10 THEN 49+pg_temp.draw('budget'||id,24)
      WHEN mix<18 THEN (ARRAY[13,1,37,25,73,85])[region_id]+pg_temp.draw('favourite'||id,3)
      WHEN mix<22 AND created_at>='2026-05-01' THEN 97+pg_temp.draw('launch'||id,2)
      ELSE 1+pg_temp.draw('product'||id,96) END AS product_id,
 CASE WHEN pg_temp.draw('quantity'||id,100)<17 THEN 2 ELSE 1 END AS units,
 (ARRAY[0,0,0,0,5,10,15,20])[1+pg_temp.draw('discount'||id,8)] AS discount
 FROM lines
)
INSERT INTO order_items (id,order_id,product_id,units,unit_price,discount_amount)
SELECT c.id,c.order_id,c.product_id,c.units,p.list_price,c.units*p.list_price*c.discount/100
FROM choice c JOIN products p ON p.id=c.product_id;

WITH attempts AS (
 SELECT o.id,o.status,o.created_at,o.delivered_at,
   CASE WHEN draw<50 THEN 'UPI' WHEN draw<70 THEN 'Credit card'
        WHEN draw<82 THEN 'Debit card' WHEN draw<94 THEN 'Cash on delivery' ELSE 'Net banking' END AS method
 FROM (SELECT id,status,created_at,delivered_at,pg_temp.draw('payment'||id,100) draw FROM orders) o
)
INSERT INTO payments (id,order_id,status,amount,payment_method,created_at)
SELECT a.id,a.id,CASE WHEN a.status='cancelled' THEN 'failed' ELSE 'captured' END,
       total,a.method,CASE WHEN method='Cash on delivery' THEN delivered_at ELSE a.created_at END
FROM attempts a JOIN (
 SELECT order_id,sum(units*unit_price-discount_amount) total FROM order_items GROUP BY order_id
) totals ON totals.order_id=a.id
WHERE a.status='completed' OR
  (a.status='pending' AND method<>'Cash on delivery' AND a.id%2=0) OR
  (a.status='cancelled' AND method<>'Cash on delivery' AND
    (pg_temp.draw('failure'||a.id,100)<25 OR
     (method='UPI' AND a.created_at>='2026-07-01' AND a.created_at<'2026-08-01')));

WITH eligible AS (
 SELECT o.id, o.delivered_at, bool_and(p.category_id=3) AS footwear
 FROM orders o JOIN order_items i ON i.order_id=o.id JOIN products p ON p.id=i.product_id
 WHERE o.status='completed' GROUP BY o.id
), ranked AS (
 SELECT id, delivered_at, footwear, row_number() OVER (ORDER BY
    pg_temp.draw('return'||id,1000000) / CASE WHEN footwear THEN 2 ELSE 1 END,id) AS position
 FROM eligible
)
INSERT INTO returns (id,item_id,units,status,refund,created_at,reason)
SELECT i.id,i.id,i.units,CASE WHEN position<=1800 THEN 'settled' ELSE 'pending' END,
 i.units*i.unit_price-i.discount_amount,
 r.delivered_at + make_interval(days=>1+pg_temp.draw('request'||r.id,4)),
 CASE WHEN footwear THEN 'Incorrect size' ELSE
 (ARRAY['Damaged product','Defective product','Wrong product delivered','Changed mind','Quality below expectations'])[1+pg_temp.draw('reason'||r.id,5)] END
FROM ranked r JOIN order_items i ON i.order_id=r.id WHERE position<=1840;

ANALYZE orders;
ANALYZE order_items;
ANALYZE payments;
ANALYZE returns;
