-- Borrado de cuenta: la fila del usuario se conserva anonimizada porque los gastos, repartos y
-- liquidaciones de los hogares compartidos la referencian y son también las cuentas de los demás.

ALTER TABLE users ADD COLUMN deleted_at timestamptz;

-- Una cuenta borrada no conserva credenciales ni su email.
ALTER TABLE users ADD CONSTRAINT ck_users_deleted_is_anonymous CHECK (
    deleted_at IS NULL
    OR (password_hash IS NULL AND NOT email_verified AND email LIKE 'deleted-%@deleted.invalid'));
