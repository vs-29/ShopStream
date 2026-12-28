-- The events each consumer group has already handled. The primary key makes a second row for the same event impossible.
CREATE TABLE processed_events (
    event_id UUID NOT NULL,
    consumer_group VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (event_id, consumer_group)
);

CREATE INDEX processed_events_by_time ON processed_events (processed_at);
