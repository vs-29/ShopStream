-- Who brings the order. A copy from the Delivery service, empty until an admin assigns a rider.
ALTER TABLE orders ADD COLUMN rider_id UUID;
ALTER TABLE orders ADD COLUMN rider_name VARCHAR(100);
ALTER TABLE orders ADD COLUMN rider_phone VARCHAR(20);
