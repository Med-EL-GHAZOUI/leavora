-- numéro volontairement éloigné de V1 pour ne pas heurter les migrations écrites en parallèle
ALTER TABLE notifications
  ADD COLUMN email_sent_at timestamptz,
  ADD COLUMN email_attempts int NOT NULL DEFAULT 0,
  ADD COLUMN email_next_at timestamptz NOT NULL DEFAULT now(),
  ADD COLUMN push_sent_at timestamptz,
  ADD COLUMN push_attempts int NOT NULL DEFAULT 0,
  ADD COLUMN push_next_at timestamptz NOT NULL DEFAULT now();

CREATE TABLE device_tokens (
  token text PRIMARY KEY,
  company_id uuid NOT NULL,
  user_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (user_id, company_id) REFERENCES users (id, company_id) ON DELETE CASCADE
);
CREATE INDEX ON device_tokens (user_id);
