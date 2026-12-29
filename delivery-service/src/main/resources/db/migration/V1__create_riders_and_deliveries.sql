-- Riders log in with their phone and a PIN. Only the scrambled PIN (BCrypt) is stored.
CREATE TABLE riders (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL UNIQUE,
    pin_hash VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('OFFLINE', 'AVAILABLE', 'ON_DELIVERY')),
    created_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

-- One delivery per order. The address and the customer are copies from OrderConfirmed.
CREATE TABLE deliveries (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE,
    order_number BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    customer_id UUID NOT NULL,
    drop_address VARCHAR(300) NOT NULL,
    customer_name VARCHAR(100) NOT NULL,
    customer_phone VARCHAR(20),
    item_count INT NOT NULL CHECK (item_count > 0),
    amount_to_collect BIGINT NOT NULL CHECK (amount_to_collect >= 0),
    rider_id UUID REFERENCES riders (id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('UNASSIGNED', 'ASSIGNED', 'PICKED_UP', 'DELIVERED')),
    ready_for_pickup BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

-- "What is this rider carrying now?" The index holds only unfinished deliveries, so it stays small.
CREATE INDEX deliveries_in_progress ON deliveries (rider_id) WHERE status IN ('ASSIGNED', 'PICKED_UP');

-- The same outbox and processed_events tables as in the other services.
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

CREATE TABLE processed_events (
    event_id UUID NOT NULL,
    consumer_group VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (event_id, consumer_group)
);

CREATE INDEX processed_events_by_time ON processed_events (processed_at);
