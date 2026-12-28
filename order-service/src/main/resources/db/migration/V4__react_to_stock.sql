-- Empty unless the order is cancelled
ALTER TABLE orders ADD COLUMN cancel_reason VARCHAR(30);

-- The events this service has already handled, the same table as in the Inventory service.
CREATE TABLE processed_events (
    event_id UUID NOT NULL,
    consumer_group VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (event_id, consumer_group)
);

CREATE INDEX processed_events_by_time ON processed_events (processed_at);
