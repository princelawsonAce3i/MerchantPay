-- MerchantPay - schéma initial du POC
-- Compatible PostgreSQL 14+ et H2 (MODE=PostgreSQL) pour le profil dev.
-- Montants en BIGINT : unités XOF (le franc CFA n'a pas de subdivision).

CREATE TABLE roles (
    id          UUID PRIMARY KEY,
    code        VARCHAR(40)  NOT NULL UNIQUE,
    label       VARCHAR(120) NOT NULL
);

CREATE TABLE users (
    id              UUID PRIMARY KEY,
    email           VARCHAR(190) NOT NULL UNIQUE,
    password_hash   VARCHAR(100) NOT NULL,
    full_name       VARCHAR(150) NOT NULL,
    phone           VARCHAR(30),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at   TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED'))
);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE merchants (
    id              UUID PRIMARY KEY,
    owner_user_id   UUID NOT NULL UNIQUE REFERENCES users (id),
    merchant_code   VARCHAR(20)  NOT NULL UNIQUE,
    business_name   VARCHAR(150) NOT NULL,
    category        VARCHAR(40)  NOT NULL,
    phone           VARCHAR(30)  NOT NULL,
    city            VARCHAR(80),
    address         VARCHAR(255),
    tax_id          VARCHAR(40),
    status          VARCHAR(20)  NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_merchants_status CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED')),
    CONSTRAINT ck_merchants_category CHECK (category IN
        ('COMMERCE', 'RESTAURANT', 'PHARMACIE', 'SERVICES', 'TRANSPORT', 'SANTE', 'EDUCATION', 'AUTRE'))
);

CREATE TABLE merchant_points_of_sale (
    id          UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchants (id),
    name        VARCHAR(120) NOT NULL,
    address     VARCHAR(255),
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_pos_name UNIQUE (merchant_id, name)
);

CREATE TABLE payment_providers (
    id          UUID PRIMARY KEY,
    code        VARCHAR(30)  NOT NULL UNIQUE,
    name        VARCHAR(120) NOT NULL,
    environment VARCHAR(20)  NOT NULL,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE payment_requests (
    id                  UUID PRIMARY KEY,
    reference           VARCHAR(40)  NOT NULL UNIQUE,
    merchant_id         UUID NOT NULL REFERENCES merchants (id),
    point_of_sale_id    UUID REFERENCES merchant_points_of_sale (id),
    provider_id         UUID NOT NULL REFERENCES payment_providers (id),
    amount              BIGINT NOT NULL,
    currency            VARCHAR(3) NOT NULL DEFAULT 'XOF',
    description         VARCHAR(140),
    status              VARCHAR(20) NOT NULL,
    idempotency_key     VARCHAR(80),
    psp_reference       VARCHAR(80) UNIQUE,
    psp_payment_url     VARCHAR(500),
    failure_reason      VARCHAR(255),
    expires_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at        TIMESTAMP WITH TIME ZONE,
    created_by          UUID NOT NULL REFERENCES users (id),
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_pr_amount CHECK (amount > 0),
    CONSTRAINT ck_pr_currency CHECK (currency = 'XOF'),
    CONSTRAINT ck_pr_status CHECK (status IN ('CREATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT uq_pr_idempotency UNIQUE (merchant_id, idempotency_key)
);
CREATE INDEX ix_pr_merchant_created ON payment_requests (merchant_id, created_at);
CREATE INDEX ix_pr_status_expires ON payment_requests (status, expires_at);

CREATE TABLE merchant_qr_codes (
    id                  UUID PRIMARY KEY,
    merchant_id         UUID NOT NULL REFERENCES merchants (id),
    payment_request_id  UUID REFERENCES payment_requests (id),
    qr_type             VARCHAR(10) NOT NULL,
    payload             VARCHAR(500) NOT NULL,
    amount              BIGINT,
    expires_at          TIMESTAMP WITH TIME ZONE,
    active              BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_qr_type CHECK (qr_type IN ('STATIC', 'DYNAMIC')),
    CONSTRAINT ck_qr_dynamic CHECK (qr_type = 'STATIC' OR payment_request_id IS NOT NULL)
);

CREATE TABLE transactions (
    id                  UUID PRIMARY KEY,
    reference           VARCHAR(40) NOT NULL UNIQUE,
    payment_request_id  UUID NOT NULL UNIQUE REFERENCES payment_requests (id),
    merchant_id         UUID NOT NULL REFERENCES merchants (id),
    provider_id         UUID NOT NULL REFERENCES payment_providers (id),
    psp_transaction_id  VARCHAR(80) NOT NULL,
    amount              BIGINT NOT NULL,
    fee_amount          BIGINT NOT NULL DEFAULT 0,
    currency            VARCHAR(3) NOT NULL DEFAULT 'XOF',
    payer_alias_masked  VARCHAR(40),
    status              VARCHAR(20) NOT NULL,
    confirmed_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_tx_amount CHECK (amount > 0 AND fee_amount >= 0),
    CONSTRAINT ck_tx_status CHECK (status IN ('CONFIRMED', 'REFUNDED')),
    CONSTRAINT uq_tx_psp UNIQUE (provider_id, psp_transaction_id)
);
CREATE INDEX ix_tx_merchant_confirmed ON transactions (merchant_id, confirmed_at);

CREATE TABLE psp_webhook_events (
    id                  UUID PRIMARY KEY,
    provider_id         UUID NOT NULL REFERENCES payment_providers (id),
    event_id            VARCHAR(80) NOT NULL,
    psp_reference       VARCHAR(80),
    payload             TEXT NOT NULL,
    processing_status   VARCHAR(20) NOT NULL,
    detail              VARCHAR(255),
    received_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_webhook_event UNIQUE (provider_id, event_id),
    CONSTRAINT ck_webhook_status CHECK (processing_status IN ('PROCESSED', 'IGNORED', 'ANOMALY'))
);

CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchants (id),
    type        VARCHAR(40)  NOT NULL,
    title       VARCHAR(120) NOT NULL,
    message     VARCHAR(500) NOT NULL,
    read_flag   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX ix_notif_merchant ON notifications (merchant_id, created_at);

CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY,
    actor_id    UUID,
    actor_label VARCHAR(190) NOT NULL,
    action      VARCHAR(60)  NOT NULL,
    entity_type VARCHAR(60),
    entity_id   VARCHAR(80),
    details     VARCHAR(1000),
    ip_address  VARCHAR(64),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX ix_audit_created ON audit_logs (created_at);

-- Données de référence
INSERT INTO roles (id, code, label) VALUES
    ('00000000-0000-0000-0000-000000000001', 'MERCHANT', 'Commerçant'),
    ('00000000-0000-0000-0000-000000000002', 'ADMIN', 'Administrateur');

INSERT INTO payment_providers (id, code, name, environment, active, created_at) VALUES
    ('00000000-0000-0000-0000-000000000101', 'SIMULATED', 'PSP simulé MerchantPay', 'DEV', TRUE, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000102', 'PISPI', 'PI-SPI BCEAO (à intégrer)', 'SANDBOX', FALSE, CURRENT_TIMESTAMP);
