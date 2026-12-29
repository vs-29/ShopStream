-- An order can hold several products. This says which one was out of stock or changed its price.
-- Empty when the order was not cancelled, or was cancelled because of the payment.
ALTER TABLE orders ADD COLUMN cancelled_product_id UUID;
