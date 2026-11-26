-- Tokens de un solo uso enviados por email: restablecer contraseña y verificar el email.
-- Como los refresh tokens, solo se guarda el SHA-256 (hex) del token.

CREATE TABLE email_tokens (
    id         uuid         PRIMARY KEY,
    user_id    uuid         NOT NULL REFERENCES users (id),
    purpose    varchar(30)  NOT NULL,
    -- Email al que se envió: verificar solo vale si el usuario sigue teniendo ese email.
    email      varchar(254) NOT NULL,
    token_hash char(64)     NOT NULL,
    created_at timestamptz  NOT NULL,
    expires_at timestamptz  NOT NULL,
    -- Canjeado o invalidado (al pedir otro del mismo tipo).
    used_at    timestamptz,
    CONSTRAINT uk_email_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT ck_email_tokens_purpose CHECK (purpose IN ('PASSWORD_RESET', 'EMAIL_VERIFICATION')),
    CONSTRAINT ck_email_tokens_expiry CHECK (expires_at > created_at)
);

CREATE INDEX ix_email_tokens_user_purpose ON email_tokens (user_id, purpose) WHERE used_at IS NULL;
