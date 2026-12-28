-- What each order has set aside. order_id UNIQUE makes a second reservation for the same order impossible.
CREATE TABLE stock_reservations (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE,
    store_id BIGINT NOT NULL REFERENCES dark_stores (id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('RESERVED', 'RELEASED', 'COMMITTED')),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE reservation_lines (
    reservation_id UUID NOT NULL REFERENCES stock_reservations (id),
    product_id UUID NOT NULL REFERENCES products (id),
    quantity INT NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (reservation_id, product_id)
);

-- The same outbox as in the Order service: events waiting to be sent to Kafka.
CREATE TABLE outbox (
    id UUID PRIMARY KEY,
    seq BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ
);

CREATE INDEX outbox_unsent ON outbox (seq) WHERE published_at IS NULL;
