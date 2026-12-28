CREATE SEQUENCE order_number_seq START WITH 1001;

CREATE TABLE orders (
    id UUID PRIMARY KEY,
    order_number BIGINT NOT NULL UNIQUE,
    customer_id UUID NOT NULL REFERENCES users (id),
    store_id BIGINT NOT NULL,
    delivery_address VARCHAR(300) NOT NULL,
    status VARCHAR(20) NOT NULL,
    total BIGINT NOT NULL CHECK (total > 0),
    created_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

-- "My orders" always asks for one customer, newest first
CREATE INDEX orders_by_customer ON orders (customer_id, created_at DESC);

CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id),
    product_id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    unit_price BIGINT NOT NULL CHECK (unit_price > 0),
    UNIQUE (order_id, product_id)
);

-- One row per "Place order" tap. The primary key makes a second row for the same tap impossible.
CREATE TABLE idempotency_keys (
    customer_id UUID NOT NULL REFERENCES users (id),
    request_key VARCHAR(100) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    order_id UUID NOT NULL REFERENCES orders (id),
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_id, request_key)
);
