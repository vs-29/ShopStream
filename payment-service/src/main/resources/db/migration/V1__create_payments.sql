-- One payment per order. order_id UNIQUE is the database's own guard against charging an order twice.
CREATE TABLE payments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE,
    amount BIGINT NOT NULL CHECK (amount > 0),
    status VARCHAR(20) NOT NULL CHECK (status IN ('CAPTURED', 'FAILED', 'VOIDING', 'VOIDED')),
    gateway_ref VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

-- A job asks for these every 10 seconds. The index holds only these rows, so it stays tiny.
CREATE INDEX payments_to_void ON payments (created_at) WHERE status = 'VOIDING';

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
