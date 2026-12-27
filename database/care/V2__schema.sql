-- =====================================================================
-- dm_care · care-service
-- APIs: POST /orders/:id/claims, POST /claims/photos, GET /me/claims,
--       GET /admin/claims, POST /admin/claims/:id/resolve, POST /contact
-- Claims may be opened up to 3 days after delivery (WINDOW_CLOSED 409).
-- A resolution triggers a refund (dm_payment) or wallet credit (dm_loyalty).
-- =====================================================================

CREATE TABLE claims (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    claim_number          citext        NOT NULL UNIQUE CHECK (claim_number ~ '^CLM-[0-9]+$'),   -- API id "CLM-466123"
    order_id              bigint        NOT NULL,                     -- → dm_order.orders.id
    order_number          citext        NOT NULL,
    customer_id           bigint        NOT NULL,                     -- → dm_customer.customer_profiles.id
    customer_name         text          NOT NULL,                     -- as shown in the admin list
    requested_resolution  text          NOT NULL CHECK (requested_resolution IN ('wallet','original','replace')),
    note                  text          CHECK (length(note) <= 2000),
    order_delivered_at    timestamptz   NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_claims_window CHECK (created_at <= order_delivered_at + interval '3 days')
);
CREATE INDEX idx_claims_order_id ON claims (order_id);
CREATE INDEX idx_claims_customer_id ON claims (customer_id, created_at DESC);

-- items: [{ index, qty, reason }]
CREATE TABLE claim_items (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    claim_id              bigint        NOT NULL REFERENCES claims (id) ON DELETE CASCADE ON UPDATE CASCADE,
    order_item_id         bigint        NOT NULL,                     -- → dm_order.order_items.id
    line_number           smallint      NOT NULL CHECK (line_number >= 0),
    item_name             text          NOT NULL,
    quantity              integer       NOT NULL CHECK (quantity > 0),
    reason                text          NOT NULL CHECK (reason IN ('Not fresh / spoiled','Damaged','Missing item','Wrong item','Wrong weight','Other')),
    amount                numeric(12,2) NOT NULL CHECK (amount >= 0),
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_claim_items_line UNIQUE (claim_id, line_number)
);

CREATE TABLE claim_photos (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    claim_id              bigint        NOT NULL REFERENCES claims (id) ON DELETE CASCADE ON UPDATE CASCADE,
    position              smallint      NOT NULL CHECK (position BETWEEN 0 AND 5),
    image_url             text          NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_claim_photos_position UNIQUE (claim_id, position)
);

-- POST /admin/claims/:id/resolve. A claim with no resolution is open.
CREATE TABLE claim_resolutions (
    claim_id              bigint        PRIMARY KEY REFERENCES claims (id) ON DELETE CASCADE ON UPDATE CASCADE,
    decision              text          NOT NULL CHECK (decision IN ('approved','rejected')),
    refund_amount         numeric(12,2) NOT NULL DEFAULT 0 CHECK (refund_amount >= 0),
    refund_destination    text          CHECK (refund_destination IN ('wallet','original')),
    reply                 text          NOT NULL,                     -- shown to the customer
    resolved_by_staff_id  bigint        NOT NULL,                     -- → dm_identity.staff_members.id
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_claim_resolutions_refund CHECK (
         (decision = 'approved' AND refund_amount > 0 AND refund_destination IS NOT NULL)
      OR (decision = 'rejected' AND refund_amount = 0 AND refund_destination IS NULL))
);

-- POST /contact { name, email, message } → ticketId "CS-20261123-0042"
CREATE TABLE contact_tickets (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_number         citext        NOT NULL UNIQUE CHECK (ticket_number ~ '^CS-[0-9]{8}-[0-9]{4,}$'),
    customer_id           bigint,                                     -- → dm_customer.customer_profiles.id
    sender_name           text          NOT NULL,
    sender_email          citext        NOT NULL CHECK (sender_email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    message               text          NOT NULL CHECK (length(message) BETWEEN 1 AND 4000),
    status                text          NOT NULL DEFAULT 'new' CHECK (status IN ('new','in_progress','closed')),
    assigned_staff_id     bigint,                                     -- → dm_identity.staff_members.id
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_contact_tickets_queue ON contact_tickets (created_at) WHERE status <> 'closed';
CREATE INDEX idx_contact_tickets_sender_email ON contact_tickets (sender_email);
CREATE INDEX idx_contact_tickets_customer_id ON contact_tickets (customer_id) WHERE customer_id IS NOT NULL;

-- Race-free daily ticket numbers:
--   INSERT INTO ticket_counters (ticket_date, last_number) VALUES (current_date, 1)
--   ON CONFLICT (ticket_date) DO UPDATE SET last_number = ticket_counters.last_number + 1 RETURNING last_number;
CREATE TABLE ticket_counters (
    ticket_date           date          PRIMARY KEY,
    last_number           integer       NOT NULL DEFAULT 0 CHECK (last_number >= 0),
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
-- View: claim lists (GET /me/claims, GET /admin/claims).
-- ---------------------------------------------------------------------
CREATE VIEW claim_overviews AS
SELECT c.id, c.claim_number, c.order_id, c.order_number, c.customer_id, c.customer_name,
       c.requested_resolution, c.note,
       COALESCE(r.decision, 'open')                                               AS status,
       (SELECT coalesce(sum(i.amount), 0) FROM claim_items i WHERE i.claim_id = c.id) AS claimed_amount,
       (SELECT count(*) FROM claim_items i WHERE i.claim_id = c.id)               AS item_count,
       (SELECT count(*) FROM claim_photos p WHERE p.claim_id = c.id)              AS photo_count,
       r.refund_amount, r.refund_destination, r.reply, r.created_at AS resolved_at,
       c.created_at
  FROM claims c
  LEFT JOIN claim_resolutions r ON r.claim_id = c.id;

SELECT attach_updated_at_triggers();
