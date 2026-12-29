-- The riders' queue: the free rider with the oldest free_since is asked first. Empty while a rider is not free.
ALTER TABLE riders ADD COLUMN free_since TIMESTAMPTZ;
UPDATE riders SET free_since = now() WHERE status = 'AVAILABLE';
ALTER TABLE riders ADD CONSTRAINT free_riders_have_a_place CHECK ((status = 'AVAILABLE') = (free_since IS NOT NULL));

-- One row each time a rider is asked: "do you want this order?"
CREATE TABLE offers (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES deliveries (order_id),
    rider_id UUID NOT NULL REFERENCES riders (id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('OFFERED', 'ACCEPTED', 'REJECTED', 'EXPIRED')),
    offered_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

-- The last safety net: an order is never offered to two riders at once, and a rider never gets two offers at once.
CREATE UNIQUE INDEX one_open_offer_per_order ON offers (order_id) WHERE status = 'OFFERED';
CREATE UNIQUE INDEX one_open_offer_per_rider ON offers (rider_id) WHERE status = 'OFFERED';
CREATE INDEX offers_by_order ON offers (order_id);

-- "Which orders wait for a rider?", oldest first
CREATE INDEX deliveries_waiting ON deliveries (created_at) WHERE status = 'UNASSIGNED';
