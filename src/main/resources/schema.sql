CREATE TABLE IF NOT EXISTS store_product (
    store_id text NOT NULL,
    sku text NOT NULL,
    name text NOT NULL,
    category text NOT NULL,
    price_paise bigint NOT NULL CHECK (price_paise > 0),
    in_stock boolean NOT NULL,
    offer_eligible boolean NOT NULL,
    PRIMARY KEY (store_id, sku)
);

CREATE TABLE IF NOT EXISTS completed_order (
    store_id text NOT NULL,
    order_id text NOT NULL,
    shopper_id text NOT NULL,
    completed_at timestamptz NOT NULL,
    PRIMARY KEY (store_id, order_id)
);

CREATE INDEX IF NOT EXISTS completed_order_history ON completed_order (store_id, completed_at);

CREATE TABLE IF NOT EXISTS order_item (
    store_id text NOT NULL,
    order_id text NOT NULL,
    sku text NOT NULL,
    quantity integer NOT NULL CHECK (quantity > 0),
    added_at_checkout boolean NOT NULL,
    PRIMARY KEY (store_id, order_id, sku),
    FOREIGN KEY (store_id, order_id) REFERENCES completed_order (store_id, order_id),
    FOREIGN KEY (store_id, sku) REFERENCES store_product (store_id, sku)
);
