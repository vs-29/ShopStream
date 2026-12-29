-- A job looks every 5 seconds for orders that waited too long. The index holds only waiting orders, so it stays tiny.
CREATE INDEX orders_still_placed ON orders (created_at) WHERE status = 'PLACED';
