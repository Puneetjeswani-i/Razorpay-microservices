-- One-time upgrade for databases created before payment.method was stored as text.
-- Run against razorpay-payment-db. Hibernate's ddl-auto does not convert existing columns.
BEGIN;
ALTER TABLE payment DROP CONSTRAINT IF EXISTS payment_method_check;
ALTER TABLE payment ALTER COLUMN method TYPE varchar(20) USING
    CASE method::text WHEN '0' THEN 'CARD' WHEN '1' THEN 'NETBANKING'
                      WHEN '2' THEN 'UPI' WHEN '3' THEN 'WALLET' ELSE method::text END;
COMMIT;
