-- =====================================================================
-- dm_identity · identity-service
-- APIs: POST /auth/login, /auth/social/:provider, /auth/otp/request,
--       /auth/otp/verify, /auth/logout, /auth/password-reset, /auth/password
--       GET/PUT/DELETE /admin/staff, GET/PUT/DELETE /admin/roles
-- OTP codes and rate limits live in Redis (5-minute TTL), not here.
-- =====================================================================

-- Shopper login accounts. Profile details (name, addresses…) live in dm_customer.
CREATE TABLE users (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- API User.id
    email               citext       UNIQUE,                                       -- EMAIL_TAKEN (409)
    phone               text         UNIQUE CHECK (phone ~ '^\+60[0-9]{8,10}$'),   -- E.164 Malaysian mobile
    password_hash       text,                                                      -- argon2id; NULL for OTP/social-only
    status              text         NOT NULL DEFAULT 'active' CHECK (status IN ('active','blocked','deleted')),
    last_login_at       timestamptz,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_users_login_method CHECK (email IS NOT NULL OR phone IS NOT NULL),
    CONSTRAINT chk_users_email_format CHECK (email IS NULL OR email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$')
);

CREATE TABLE user_social_logins (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id             bigint       NOT NULL REFERENCES users (id) ON DELETE CASCADE ON UPDATE CASCADE,
    provider            text         NOT NULL CHECK (provider IN ('google','facebook','apple')),
    provider_subject    text         NOT NULL,                                     -- provider's stable user id
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_social_logins_provider_subject UNIQUE (provider, provider_subject)
);
CREATE INDEX idx_user_social_logins_user_id ON user_social_logins (user_id);

-- Permission catalogue and roles (Settings › Staff & roles).
CREATE TABLE permissions (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                citext       NOT NULL UNIQUE,                              -- orders, catalog, marketing…
    label               text         NOT NULL,
    sort_order          smallint     NOT NULL DEFAULT 0,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE roles (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                citext       NOT NULL UNIQUE,                              -- API role id: owner, packer…
    label               citext       NOT NULL UNIQUE,                              -- NAME_TAKEN (409)
    is_locked           boolean      NOT NULL DEFAULT false,                       -- Owner: always full access
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE role_permissions (
    role_id             bigint       NOT NULL REFERENCES roles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    permission_id       bigint       NOT NULL REFERENCES permissions (id) ON DELETE CASCADE ON UPDATE CASCADE,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (role_id, permission_id)
);
CREATE INDEX idx_role_permissions_permission_id ON role_permissions (permission_id);

CREATE TABLE staff_members (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- API staff id
    full_name           text         NOT NULL CHECK (length(full_name) BETWEEN 1 AND 120),
    email               citext       NOT NULL UNIQUE,                              -- EMAIL_TAKEN (409)
    role_id             bigint       NOT NULL REFERENCES roles (id) ON DELETE RESTRICT ON UPDATE CASCADE,  -- IN_USE (409)
    password_hash       text,                                                      -- NULL until the invite is accepted
    mfa_secret_encrypted bytea,                                                    -- encrypted by the app (KMS)
    is_active           boolean      NOT NULL DEFAULT true,
    invite_token_hash   bytea        UNIQUE,
    invited_at          timestamptz,
    last_login_at       timestamptz,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_staff_members_role_id ON staff_members (role_id);

-- Rotating refresh tokens (access tokens are 15-minute JWTs, not stored).
-- Re-use of a rotated token revokes its whole family.
CREATE TABLE refresh_tokens (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id             bigint       REFERENCES users (id) ON DELETE CASCADE ON UPDATE CASCADE,
    staff_member_id     bigint       REFERENCES staff_members (id) ON DELETE CASCADE ON UPDATE CASCADE,
    family_id           uuid         NOT NULL,
    token_hash          bytea        NOT NULL UNIQUE,                              -- sha256(token)
    user_agent          text,
    expires_at          timestamptz  NOT NULL,
    revoked_at          timestamptz,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_refresh_tokens_one_owner CHECK (num_nonnulls(user_id, staff_member_id) = 1),
    CONSTRAINT chk_refresh_tokens_expiry CHECK (expires_at > created_at)
);
CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_refresh_tokens_staff_member_id ON refresh_tokens (staff_member_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens (family_id);

-- POST /auth/password-reset → e-mail link; POST /auth/password → TOKEN_EXPIRED (410)
CREATE TABLE password_reset_tokens (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id             bigint       NOT NULL REFERENCES users (id) ON DELETE CASCADE ON UPDATE CASCADE,
    token_hash          bytea        NOT NULL UNIQUE,
    expires_at          timestamptz  NOT NULL,
    used_at             timestamptz,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_password_reset_tokens_user_id ON password_reset_tokens (user_id);

-- ---------------------------------------------------------------------
-- View: effective permissions per staff member (used to build the staff JWT).
-- Locked roles (Owner) get every permission.
-- ---------------------------------------------------------------------
CREATE VIEW staff_permissions AS
SELECT s.id AS staff_member_id, s.public_id AS staff_public_id, r.code AS role_code, p.code AS permission_code
  FROM staff_members s
  JOIN roles r ON r.id = s.role_id
  JOIN permissions p ON r.is_locked
                     OR EXISTS (SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id)
 WHERE s.is_active;

SELECT attach_updated_at_triggers();
