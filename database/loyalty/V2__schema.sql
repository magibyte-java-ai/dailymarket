-- =====================================================================
-- dm_loyalty · wallet-loyalty-service
-- APIs: GET /me/wallet, GET /me/points, GET /me/referral,
--       POST /me/referral/invites, POST /me/referral/redeem,
--       POST /checkout/rewards, POST /admin/customers/:id/wallet
-- Wallet and points are append-only ledgers. Balances are computed by
-- views; triggers lock the account row and refuse any entry that would
-- take a balance below zero (INSUFFICIENT_BALANCE / POINTS_TOO_FEW).
-- =====================================================================

-- Single-row rules (GET /me/points returns them).
CREATE TABLE loyalty_settings (
    id                        smallint      PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    points_earned_per_ringgit integer       NOT NULL DEFAULT 1   CHECK (points_earned_per_ringgit >= 0),
    points_per_ringgit_redeemed integer     NOT NULL DEFAULT 100 CHECK (points_per_ringgit_redeemed > 0),   -- 100 pts = RM1
    min_points_to_redeem      integer       NOT NULL DEFAULT 500 CHECK (min_points_to_redeem >= 0),
    max_redeem_percent        numeric(5,2)  NOT NULL DEFAULT 50.00 CHECK (max_redeem_percent BETWEEN 0 AND 100),
    referral_reward_amount    numeric(12,2) NOT NULL DEFAULT 10.00 CHECK (referral_reward_amount >= 0),
    referral_min_order_amount numeric(12,2) NOT NULL DEFAULT 60.00 CHECK (referral_min_order_amount >= 0),
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------- wallet
CREATE TABLE wallet_accounts (
    customer_id               bigint        PRIMARY KEY,           -- → dm_customer.customer_profiles.id
    currency                  char(3)       NOT NULL DEFAULT 'MYR' CHECK (currency = 'MYR'),
    is_frozen                 boolean       NOT NULL DEFAULT false,
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now()
);

-- wallet.txns { type refund|referral|credit|debit|spend, amount, note }
CREATE TABLE wallet_transactions (
    id                        bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id                 uuid          NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    customer_id               bigint        NOT NULL REFERENCES wallet_accounts (customer_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    transaction_type          text          NOT NULL CHECK (transaction_type IN ('refund','referral','credit','debit','spend','restore')),
    amount                    numeric(12,2) NOT NULL CHECK (amount <> 0),       -- + money in, − money out
    note                      text          NOT NULL,                           -- shown to the customer (REASON_REQUIRED)
    reference_type            text          NOT NULL CHECK (reference_type IN ('order','claim','refund','referral','staff')),
    reference_id              text          NOT NULL,
    staff_member_id           bigint,                                           -- → dm_identity.staff_members.id
    created_at                timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_wallet_transactions_reference UNIQUE (reference_type, reference_id, transaction_type),
    CONSTRAINT chk_wallet_transactions_sign CHECK ((transaction_type IN ('debit','spend')) = (amount < 0))
);
CREATE INDEX idx_wallet_transactions_customer_id ON wallet_transactions (customer_id, created_at DESC) INCLUDE (transaction_type, amount);
COMMENT ON TABLE wallet_transactions IS 'APPEND-ONLY: wallet ledger';

CREATE OR REPLACE FUNCTION enforce_wallet_balance() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE acct wallet_accounts%ROWTYPE; balance numeric;
BEGIN
  SELECT * INTO acct FROM wallet_accounts WHERE customer_id = NEW.customer_id FOR UPDATE;   -- serialise per customer
  IF acct.is_frozen AND NEW.amount < 0 THEN
    RAISE EXCEPTION 'WALLET_FROZEN' USING ERRCODE = 'check_violation';
  END IF;
  SELECT coalesce(sum(amount), 0) INTO balance FROM wallet_transactions WHERE customer_id = NEW.customer_id;
  IF balance + NEW.amount < 0 THEN
    RAISE EXCEPTION 'INSUFFICIENT_BALANCE: you can remove up to %', balance USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_wallet_transactions_balance BEFORE INSERT ON wallet_transactions
FOR EACH ROW EXECUTE FUNCTION enforce_wallet_balance();

-- ---------------------------------------------------------------- points
CREATE TABLE points_accounts (
    customer_id               bigint        PRIMARY KEY,            -- → dm_customer.customer_profiles.id
    tier                      text          NOT NULL DEFAULT 'member' CHECK (tier IN ('member','silver','gold')),
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now()
);

-- points.txns { type earn|redeem|restore }. Points earned on an order are 'pending'
-- until it is delivered, then move to 'available' (two rows: −pending, +available).
CREATE TABLE points_transactions (
    id                        bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id                 uuid          NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    customer_id               bigint        NOT NULL REFERENCES points_accounts (customer_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    transaction_type          text          NOT NULL CHECK (transaction_type IN ('earn','release','redeem','restore','expire','adjust','cancel')),
    balance_bucket            text          NOT NULL CHECK (balance_bucket IN ('pending','available')),
    points                    integer       NOT NULL CHECK (points <> 0),
    note                      text          NOT NULL,                           -- "Order DM-888801 delivered"
    reference_type            text          NOT NULL CHECK (reference_type IN ('order','referral','staff','promotion')),
    reference_id              text          NOT NULL,
    expires_on                date,
    created_at                timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_points_transactions_reference UNIQUE (reference_type, reference_id, transaction_type, balance_bucket)
);
CREATE INDEX idx_points_transactions_customer_id ON points_transactions (customer_id, created_at DESC);
CREATE INDEX idx_points_transactions_expiring ON points_transactions (expires_on) WHERE expires_on IS NOT NULL;
COMMENT ON TABLE points_transactions IS 'APPEND-ONLY: points ledger';

CREATE OR REPLACE FUNCTION enforce_points_balance() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE balance integer;
BEGIN
  PERFORM 1 FROM points_accounts WHERE customer_id = NEW.customer_id FOR UPDATE;
  SELECT coalesce(sum(points), 0) INTO balance
    FROM points_transactions WHERE customer_id = NEW.customer_id AND balance_bucket = NEW.balance_bucket;
  IF balance + NEW.points < 0 THEN
    RAISE EXCEPTION 'POINTS_TOO_FEW: only % % points', balance, NEW.balance_bucket USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_points_transactions_balance BEFORE INSERT ON points_transactions
FOR EACH ROW EXECUTE FUNCTION enforce_points_balance();

-- -------------------------------------------------------------- referrals
CREATE TABLE referral_codes (
    id                        bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id               bigint        NOT NULL UNIQUE,           -- → dm_customer.customer_profiles.id (the referrer)
    code                      citext        NOT NULL UNIQUE CHECK (code ~ '^[A-Za-z0-9]{4,20}$'),   -- "JOHNDAILY10"
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now()
);

-- POST /me/referral/redeem: once per customer (ALREADY_REDEEMED), never your own code (OWN_CODE).
CREATE TABLE referrals (
    id                        bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    referral_code_id          bigint        NOT NULL REFERENCES referral_codes (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    referee_customer_id       bigint        NOT NULL UNIQUE,           -- → dm_customer.customer_profiles.id
    status                    text          NOT NULL DEFAULT 'joined' CHECK (status IN ('joined','completed','rejected')),
    qualifying_order_id       bigint,                                  -- → dm_order.orders.id
    reward_amount             numeric(12,2) NOT NULL CHECK (reward_amount >= 0),
    completed_at              timestamptz,
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_referrals_completed CHECK (status <> 'completed' OR (completed_at IS NOT NULL AND qualifying_order_id IS NOT NULL))
);
CREATE INDEX idx_referrals_referral_code_id ON referrals (referral_code_id);

CREATE OR REPLACE FUNCTION forbid_self_referral() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  IF EXISTS (SELECT 1 FROM referral_codes WHERE id = NEW.referral_code_id AND customer_id = NEW.referee_customer_id) THEN
    RAISE EXCEPTION 'OWN_CODE: you can''t use your own code' USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_referrals_not_self BEFORE INSERT OR UPDATE OF referral_code_id, referee_customer_id ON referrals
FOR EACH ROW EXECUTE FUNCTION forbid_self_referral();

-- POST /me/referral/invites { to } → invites[] { name, status invited|joined|completed }
CREATE TABLE referral_invites (
    id                        bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id                 uuid          NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    referral_code_id          bigint        NOT NULL REFERENCES referral_codes (id) ON DELETE CASCADE ON UPDATE CASCADE,
    invitee_contact           citext        NOT NULL,                  -- e-mail or phone
    invitee_name              text,
    status                    text          NOT NULL DEFAULT 'invited' CHECK (status IN ('invited','joined','completed')),
    referral_id               bigint        REFERENCES referrals (id) ON DELETE SET NULL ON UPDATE CASCADE,
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_referral_invites_contact UNIQUE (referral_code_id, invitee_contact)
);
CREATE INDEX idx_referral_invites_referral_id ON referral_invites (referral_id) WHERE referral_id IS NOT NULL;

-- ---------------------------------------------------------------------
-- Views: balances (GET /me/wallet, /me/points, checkout rewards)
-- ---------------------------------------------------------------------
CREATE VIEW wallet_balances AS
SELECT a.customer_id, a.currency, coalesce(sum(t.amount), 0)::numeric(12,2) AS balance, max(t.created_at) AS last_activity_at
  FROM wallet_accounts a
  LEFT JOIN wallet_transactions t ON t.customer_id = a.customer_id
 GROUP BY a.customer_id, a.currency;

CREATE VIEW points_balances AS
SELECT a.customer_id, a.tier,
       coalesce(sum(t.points) FILTER (WHERE t.balance_bucket = 'available'), 0) AS available_points,
       coalesce(sum(t.points) FILTER (WHERE t.balance_bucket = 'pending'), 0)   AS pending_points,
       (coalesce(sum(t.points) FILTER (WHERE t.balance_bucket = 'available'), 0)
         / s.points_per_ringgit_redeemed::numeric)::numeric(12,2)                AS available_value
  FROM points_accounts a
  CROSS JOIN loyalty_settings s
  LEFT JOIN points_transactions t ON t.customer_id = a.customer_id
 GROUP BY a.customer_id, a.tier, s.points_per_ringgit_redeemed;

SELECT attach_updated_at_triggers();
