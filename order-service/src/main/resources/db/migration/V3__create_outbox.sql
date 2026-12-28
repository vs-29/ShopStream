-- Events waiting to be sent to Kafka. A row is saved in the same transaction as the order it is about.
CREATE TABLE outbox (
    id UUID PRIMARY KEY,
    seq BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ
);

-- The relay asks for unsent rows twice a second. This index holds only those rows, so it stays tiny.
CREATE INDEX outbox_unsent ON outbox (seq) WHERE published_at IS NULL;
