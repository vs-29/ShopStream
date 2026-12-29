-- The 4-digit code the customer tells the rider at the door. Only this table has it in plain digits, because the
-- customer must see it. Delivery gets a scrambled version. Empty before the payment and after the delivery.
ALTER TABLE orders ADD COLUMN delivery_otp VARCHAR(4);
