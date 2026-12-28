-- Iniciar sesión con Apple.
ALTER TABLE user_identities DROP CONSTRAINT ck_user_identities_provider;
ALTER TABLE user_identities
    ADD CONSTRAINT ck_user_identities_provider CHECK (provider IN ('GOOGLE', 'APPLE'));
