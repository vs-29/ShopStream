-- The customer's delivery code, scrambled with BCrypt. Empty for orders confirmed before the code existed,
-- and cleared after the delivery.
ALTER TABLE deliveries ADD COLUMN otp_hash VARCHAR(100);

-- Wrong codes so far. After 5 the handover is locked until an admin unlocks it.
ALTER TABLE deliveries ADD COLUMN otp_attempts INT NOT NULL DEFAULT 0 CHECK (otp_attempts BETWEEN 0 AND 5);
