-- jetons : seule l'empreinte SHA-256 est conservée
CREATE TABLE refresh_tokens (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  family_id uuid NOT NULL,
  token_hash text NOT NULL UNIQUE,
  expires_at timestamptz NOT NULL,
  revoked_at timestamptz
);
CREATE INDEX ON refresh_tokens (user_id);
CREATE INDEX ON refresh_tokens (family_id);

-- invitation et mot de passe oublié : usage unique
CREATE TABLE password_tokens (
  token_hash text PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  purpose text NOT NULL CHECK (purpose IN ('INVITE', 'RESET')),
  expires_at timestamptz NOT NULL,
  used_at timestamptz
);
CREATE INDEX ON password_tokens (user_id);

CREATE TABLE login_attempts (
  key text PRIMARY KEY,
  attempts int NOT NULL,
  window_start timestamptz NOT NULL
);

-- dernier mois crédité (0 à 12) et report déjà effectué : les traitements sont rejouables
ALTER TABLE leave_balances ADD COLUMN accrued_month int NOT NULL DEFAULT 0 CHECK (accrued_month BETWEEN 0 AND 12);
ALTER TABLE leave_balances ADD COLUMN carry_over_done boolean NOT NULL DEFAULT false;
-- les soldes antérieurs ont été saisis en totalité : ne pas les créditer une seconde fois
UPDATE leave_balances SET accrued_month = 12, carry_over_done = true;

-- un justificatif est d'abord déposé, puis rattaché à la demande
ALTER TABLE attachments ALTER COLUMN request_id DROP NOT NULL;
ALTER TABLE attachments ADD COLUMN employee_id uuid NOT NULL;
ALTER TABLE attachments ADD COLUMN size_bytes bigint NOT NULL;
ALTER TABLE attachments ADD COLUMN created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE attachments ADD FOREIGN KEY (employee_id, company_id) REFERENCES employees (id, company_id);
CREATE INDEX ON attachments (request_id);
