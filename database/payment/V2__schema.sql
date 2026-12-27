-- =====================================================================
-- dm_payment · payment-service
-- APIs: POST /payments/ipay88, PUT /payments/:id (iPay88 callback),
--       GET /payment-methods, POST /admin/orders/:id/refund, and the
--       refunds behind cancellations, claims and packing adjustments
-- Card numbers never reach us (iPay88 holds them). Money movements are
-- an append-only ledger; balances are computed by the view below.
-- =====================================================================

-- FPX banks and e-wallets offered at checkout (GET /payment-methods).
CREATE TABLE payment_providers (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_method        text          NOT NULL CHECK (payment_method IN ('fpx','ewallet')),
    code                  citext        NOT NULL UNIQUE,              -- 'maybank2u', 'tng'
    name                  text          NOT NULL,                     -- "Touch 'n Go eWallet"
    gateway_code          text,                                       -- iPay88 PaymentId
    is_active             boolean       NOT NULL DEFAULT true,
    sort_order            integer       NOT NULL DEFAULT 0,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE payment_settings (
    id                    smallint      PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    is_cod_enabled        boolean       NOT NULL DEFAULT true,
    cod_max_amount        numeric(12,2) NOT NULL DEFAULT 300.00 CHECK (cod_max_amount > 0),   -- COD_LIMIT
    intent_ttl_minutes    integer       NOT NULL DEFAULT 15 CHECK (intent_ttl_minutes BETWEEN 1 AND 120),
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE payment_intents (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id              bigint        NOT NULL UNIQUE,              -- → dm_order.orders.id
    order_number          citext        NOT NULL UNIQUE,              -- iPay88 RefNo
    customer_id           bigint,                                     -- → dm_customer.customer_profiles.id
    payment_method        text          NOT NULL CHECK (payment_method IN ('fpx','card','ewallet','cod')),
    payment_provider_id   bigint        REFERENCES payment_providers (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    currency              char(3)       NOT NULL DEFAULT 'MYR' CHECK (currency = 'MYR'),
    amount                numeric(12,2) NOT NULL CHECK (amount >= 0),
    weight_hold_amount    numeric(12,2) NOT NULL DEFAULT 0 CHECK (weight_hold_amount >= 0),
    status                text          NOT NULL DEFAULT 'created' CHECK (status IN
                          ('created','redirected','authorized','paid','partially_refunded','refunded','voided','failed','cod_due','cod_collected')),
    gateway_transaction_id text         UNIQUE,                       -- iPay88 TransId
    paid_at               timestamptz,
    expires_at            timestamptz   NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_payment_intents_provider CHECK (payment_method IN ('card','cod') OR payment_provider_id IS NOT NULL)
);
CREATE INDEX idx_payment_intents_customer_id ON payment_intents (customer_id) WHERE customer_id IS NOT NULL;
CREATE INDEX idx_payment_intents_provider_id ON payment_intents (payment_provider_id);
CREATE INDEX idx_payment_intents_expiring ON payment_intents (expires_at) WHERE status IN ('created','redirected');

-- Money movements. Unique per (intent, type, reference): a retried capture or refund can never move money twice.
CREATE TABLE payment_transactions (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_intent_id     bigint        NOT NULL REFERENCES payment_intents (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    transaction_type      text          NOT NULL CHECK (transaction_type IN ('authorize','capture','void','refund','cod_collect','chargeback')),
    amount                numeric(12,2) NOT NULL CHECK (amount > 0),
    reference_type        text          NOT NULL CHECK (reference_type IN ('order','adjustment','claim','cancellation','manual')),
    reference_id          text          NOT NULL,
    gateway_reference     text,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_payment_transactions_reference UNIQUE (payment_intent_id, transaction_type, reference_type, reference_id)
);
CREATE INDEX idx_payment_transactions_created_at ON payment_transactions USING brin (created_at);
COMMENT ON TABLE payment_transactions IS 'APPEND-ONLY: payment ledger';

-- Captures can't exceed what was authorised; refunds can't exceed what was collected (OVER_REFUND 422).
CREATE OR REPLACE FUNCTION enforce_payment_limits() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE pi payment_intents%ROWTYPE; authorized numeric; collected numeric; refunded numeric; voided numeric;
BEGIN
  SELECT * INTO pi FROM payment_intents WHERE id = NEW.payment_intent_id FOR UPDATE;   -- serialise per intent
  SELECT coalesce(sum(amount) FILTER (WHERE transaction_type = 'authorize'), 0),
         coalesce(sum(amount) FILTER (WHERE transaction_type IN ('capture','cod_collect')), 0),
         coalesce(sum(amount) FILTER (WHERE transaction_type IN ('refund','chargeback')), 0),
         coalesce(sum(amount) FILTER (WHERE transaction_type = 'void'), 0)
    INTO authorized, collected, refunded, voided
    FROM payment_transactions WHERE payment_intent_id = NEW.payment_intent_id;
  IF NEW.transaction_type = 'capture' AND collected + voided + NEW.amount > authorized THEN
    RAISE EXCEPTION 'OVER_CAPTURE: only % left to capture', authorized - collected - voided USING ERRCODE = 'check_violation';
  ELSIF NEW.transaction_type = 'void' AND collected + voided + NEW.amount > authorized THEN
    RAISE EXCEPTION 'OVER_VOID: only % left to void', authorized - collected - voided USING ERRCODE = 'check_violation';
  ELSIF NEW.transaction_type IN ('refund','chargeback') AND refunded + NEW.amount > collected THEN
    RAISE EXCEPTION 'OVER_REFUND: you can refund up to %', collected - refunded USING ERRCODE = 'check_violation';
  ELSIF NEW.transaction_type = 'cod_collect' AND pi.payment_method <> 'cod' THEN
    RAISE EXCEPTION 'cod_collect is only for cash-on-delivery payments' USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_payment_transactions_limits BEFORE INSERT ON payment_transactions
FOR EACH ROW EXECUTE FUNCTION enforce_payment_limits();

-- Raw gateway traffic (redirect form, callbacks, re-queries) for disputes. Partitioned by month.
CREATE TABLE gateway_messages (
    id                    bigint        GENERATED ALWAYS AS IDENTITY,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    payment_intent_id     bigint        NOT NULL REFERENCES payment_intents (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    direction             text          NOT NULL CHECK (direction IN ('outbound','inbound')),
    message_type          text          NOT NULL CHECK (message_type IN ('redirect','callback','backend_post','requery','refund')),
    body                  jsonb         NOT NULL,
    is_signature_valid    boolean,
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
CREATE INDEX idx_gateway_messages_payment_intent_id ON gateway_messages (payment_intent_id, created_at);
COMMENT ON TABLE gateway_messages IS 'APPEND-ONLY: gateway request/response log';

-- RefundRecord { id "RF-466123", amount, to original|wallet, reason, status processing|completed }
CREATE TABLE refunds (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    refund_number         citext        NOT NULL UNIQUE CHECK (refund_number ~ '^RF-[0-9]+$'),
    payment_intent_id     bigint        NOT NULL REFERENCES payment_intents (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    amount                numeric(12,2) NOT NULL CHECK (amount > 0),
    destination           text          NOT NULL CHECK (destination IN ('original','wallet')),
    reason                text          NOT NULL,                     -- "Weight / item adjustment", "Goodwill"
    reference_type        text          NOT NULL CHECK (reference_type IN ('adjustment','claim','cancellation','manual')),
    reference_id          text          NOT NULL,
    status                text          NOT NULL DEFAULT 'processing' CHECK (status IN ('processing','completed','failed')),
    requested_by_staff_id bigint,                                     -- → dm_identity.staff_members.id
    gateway_reference     text,
    completed_at          timestamptz,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_refunds_reference UNIQUE (reference_type, reference_id),   -- one refund per claim / adjustment / cancellation
    CONSTRAINT chk_refunds_completed CHECK (status <> 'completed' OR completed_at IS NOT NULL)
);
CREATE INDEX idx_refunds_payment_intent_id ON refunds (payment_intent_id);
CREATE INDEX idx_refunds_processing ON refunds (created_at) WHERE status = 'processing';

-- ---------------------------------------------------------------------
-- View: running totals per payment (order detail, refund limits in admin).
-- ---------------------------------------------------------------------
CREATE VIEW payment_balances AS
SELECT pi.id AS payment_intent_id, pi.order_id, pi.order_number, pi.payment_method, pi.status, pi.amount,
       coalesce(sum(t.amount) FILTER (WHERE t.transaction_type = 'authorize'), 0)                     AS authorized_amount,
       coalesce(sum(t.amount) FILTER (WHERE t.transaction_type IN ('capture','cod_collect')), 0)      AS collected_amount,
       coalesce(sum(t.amount) FILTER (WHERE t.transaction_type IN ('refund','chargeback')), 0)        AS refunded_amount,
       coalesce(sum(t.amount) FILTER (WHERE t.transaction_type IN ('capture','cod_collect')), 0)
     - coalesce(sum(t.amount) FILTER (WHERE t.transaction_type IN ('refund','chargeback')), 0)        AS refundable_amount
  FROM payment_intents pi
  LEFT JOIN payment_transactions t ON t.payment_intent_id = pi.id
 GROUP BY pi.id;

SELECT attach_updated_at_triggers();
SELECT ensure_partitions();
