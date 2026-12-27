CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE companies (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL,
  logo_url text,
  country text NOT NULL DEFAULT 'MA',
  timezone text NOT NULL DEFAULT 'Africa/Casablanca',
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED')),
  created_at timestamptz NOT NULL DEFAULT now()
);

-- company_id est nul uniquement pour le Super Admin
CREATE TABLE users (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid REFERENCES companies,
  email text NOT NULL,
  password_hash text NOT NULL,
  active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (id, company_id)
);
CREATE UNIQUE INDEX users_email_uk ON users (lower(email));

CREATE TABLE user_roles (
  user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  role text NOT NULL CHECK (role IN ('SUPER_ADMIN', 'COMPANY_ADMIN', 'HR', 'MANAGER', 'EMPLOYEE')),
  PRIMARY KEY (user_id, role)
);

CREATE TABLE departments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies,
  name text NOT NULL,
  head_employee_id uuid,
  min_present int NOT NULL DEFAULT 0 CHECK (min_present >= 0),
  active boolean NOT NULL DEFAULT true,
  UNIQUE (id, company_id),
  UNIQUE (company_id, name)
);

CREATE TABLE employees (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies,
  user_id uuid UNIQUE,
  department_id uuid NOT NULL,
  manager_id uuid,
  matricule text NOT NULL,
  first_name text NOT NULL,
  last_name text NOT NULL,
  phone text,
  position text,
  hire_date date NOT NULL,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
  UNIQUE (id, company_id),
  UNIQUE (company_id, matricule),
  FOREIGN KEY (user_id, company_id) REFERENCES users (id, company_id),
  FOREIGN KEY (department_id, company_id) REFERENCES departments (id, company_id),
  FOREIGN KEY (manager_id, company_id) REFERENCES employees (id, company_id)
);
ALTER TABLE departments ADD FOREIGN KEY (head_employee_id, company_id) REFERENCES employees (id, company_id);

CREATE TABLE contracts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  employee_id uuid NOT NULL,
  type text NOT NULL,
  start_date date NOT NULL,
  end_date date,
  CHECK (end_date IS NULL OR end_date >= start_date),
  FOREIGN KEY (employee_id, company_id) REFERENCES employees (id, company_id)
);

CREATE TABLE leave_types (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies,
  code text NOT NULL,
  name text NOT NULL,
  deducts_balance boolean NOT NULL DEFAULT true,
  requires_attachment boolean NOT NULL DEFAULT false,
  active boolean NOT NULL DEFAULT true,
  UNIQUE (id, company_id),
  UNIQUE (company_id, code)
);

CREATE TABLE leave_policies (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  leave_type_id uuid NOT NULL,
  name text NOT NULL,
  version int NOT NULL DEFAULT 1,
  days_per_month numeric(5, 2) NOT NULL CHECK (days_per_month >= 0),
  max_carry_over numeric(5, 2) NOT NULL DEFAULT 0,
  counting_mode text NOT NULL CHECK (counting_mode IN ('WORKING', 'CALENDAR')),
  valid_from date NOT NULL,
  UNIQUE (id, company_id),
  UNIQUE (company_id, leave_type_id, name, version),
  FOREIGN KEY (leave_type_id, company_id) REFERENCES leave_types (id, company_id)
);

CREATE TABLE leave_policy_assignments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  employee_id uuid NOT NULL,
  policy_id uuid NOT NULL,
  date_from date NOT NULL,
  date_to date,
  CHECK (date_to IS NULL OR date_to >= date_from),
  FOREIGN KEY (employee_id, company_id) REFERENCES employees (id, company_id),
  FOREIGN KEY (policy_id, company_id) REFERENCES leave_policies (id, company_id)
);

CREATE TABLE leave_balances (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  employee_id uuid NOT NULL,
  leave_type_id uuid NOT NULL,
  year int NOT NULL,
  acquired numeric(6, 2) NOT NULL DEFAULT 0,
  carried_over numeric(6, 2) NOT NULL DEFAULT 0,
  adjusted numeric(6, 2) NOT NULL DEFAULT 0,
  taken numeric(6, 2) NOT NULL DEFAULT 0 CHECK (taken >= 0),
  pending numeric(6, 2) NOT NULL DEFAULT 0 CHECK (pending >= 0),
  lock_version bigint NOT NULL DEFAULT 0,
  UNIQUE (id, company_id),
  UNIQUE (employee_id, leave_type_id, year),
  FOREIGN KEY (employee_id, company_id) REFERENCES employees (id, company_id),
  FOREIGN KEY (leave_type_id, company_id) REFERENCES leave_types (id, company_id)
);

CREATE TABLE holidays (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies,
  date date NOT NULL,
  label text NOT NULL,
  UNIQUE (company_id, date)
);

CREATE TABLE leave_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  employee_id uuid NOT NULL,
  leave_type_id uuid NOT NULL,
  policy_id uuid NOT NULL,
  start_date date NOT NULL,
  end_date date NOT NULL,
  start_half_day boolean NOT NULL DEFAULT false,
  end_half_day boolean NOT NULL DEFAULT false,
  days numeric(5, 2) NOT NULL CHECK (days > 0),
  reason text,
  status text NOT NULL CHECK (status IN ('BROUILLON', 'EN_ATTENTE', 'APPROUVEE', 'REFUSEE', 'ANNULEE')),
  created_at timestamptz NOT NULL DEFAULT now(),
  -- une demi-journée commence ou finit à midi
  period tsrange GENERATED ALWAYS AS (tsrange(
    start_date + CASE WHEN start_half_day THEN time '12:00' ELSE time '00:00' END,
    CASE WHEN end_half_day THEN end_date + time '12:00' ELSE (end_date + 1) + time '00:00' END
  )) STORED,
  CHECK (end_date >= start_date),
  CHECK (end_date > start_date OR NOT (start_half_day AND end_half_day)),
  UNIQUE (id, company_id),
  FOREIGN KEY (employee_id, company_id) REFERENCES employees (id, company_id),
  FOREIGN KEY (leave_type_id, company_id) REFERENCES leave_types (id, company_id),
  FOREIGN KEY (policy_id, company_id) REFERENCES leave_policies (id, company_id),
  CONSTRAINT leave_requests_no_overlap
    EXCLUDE USING gist (employee_id WITH =, period WITH &&) WHERE (status IN ('EN_ATTENTE', 'APPROUVEE'))
);
CREATE INDEX ON leave_requests (company_id, status, start_date);
CREATE INDEX ON leave_requests (employee_id, start_date);

CREATE TABLE leave_balance_transactions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  balance_id uuid NOT NULL,
  request_id uuid,
  kind text NOT NULL CHECK (kind IN ('ACQUISITION', 'CARRY_OVER', 'ADJUSTMENT', 'RESERVATION', 'RELEASE', 'DEBIT', 'CREDIT')),
  days numeric(6, 2) NOT NULL,
  reason text,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (balance_id, company_id) REFERENCES leave_balances (id, company_id),
  FOREIGN KEY (request_id, company_id) REFERENCES leave_requests (id, company_id),
  FOREIGN KEY (created_by, company_id) REFERENCES users (id, company_id)
);

CREATE TABLE attachments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  request_id uuid NOT NULL,
  file_name text NOT NULL,
  storage_key text NOT NULL,
  mime_type text NOT NULL,
  FOREIGN KEY (request_id, company_id) REFERENCES leave_requests (id, company_id)
);

CREATE TABLE approval_workflows (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL REFERENCES companies,
  name text NOT NULL,
  version int NOT NULL DEFAULT 1,
  active boolean NOT NULL DEFAULT true,
  UNIQUE (id, company_id),
  UNIQUE (company_id, name, version)
);

CREATE TABLE workflow_steps (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  workflow_id uuid NOT NULL,
  position int NOT NULL CHECK (position > 0),
  approver_kind text NOT NULL CHECK (approver_kind IN ('DIRECT_MANAGER', 'UPPER_MANAGER', 'HR', 'USER')),
  approver_user_id uuid,
  delegable boolean NOT NULL DEFAULT false,
  sla_days int,
  min_days numeric(5, 2) NOT NULL DEFAULT 0,
  refusal_comment_required boolean NOT NULL DEFAULT true,
  UNIQUE (workflow_id, position),
  FOREIGN KEY (workflow_id, company_id) REFERENCES approval_workflows (id, company_id),
  FOREIGN KEY (approver_user_id, company_id) REFERENCES users (id, company_id)
);

CREATE TABLE approval_instances (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  request_id uuid NOT NULL UNIQUE,
  workflow_id uuid NOT NULL,
  current_step int NOT NULL,
  status text NOT NULL CHECK (status IN ('IN_PROGRESS', 'APPROVED', 'REJECTED', 'CANCELLED')),
  UNIQUE (id, company_id),
  FOREIGN KEY (request_id, company_id) REFERENCES leave_requests (id, company_id),
  FOREIGN KEY (workflow_id, company_id) REFERENCES approval_workflows (id, company_id)
);

CREATE TABLE approval_actions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  instance_id uuid NOT NULL,
  step_position int NOT NULL,
  actor_employee_id uuid NOT NULL,
  decision text NOT NULL CHECK (decision IN ('APPROVED', 'REJECTED')),
  comment text,
  decided_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (instance_id, step_position),
  FOREIGN KEY (instance_id, company_id) REFERENCES approval_instances (id, company_id),
  FOREIGN KEY (actor_employee_id, company_id) REFERENCES employees (id, company_id)
);

CREATE TABLE delegations (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  from_employee_id uuid NOT NULL,
  to_employee_id uuid NOT NULL,
  date_from date NOT NULL,
  date_to date NOT NULL,
  CHECK (date_to >= date_from),
  CHECK (from_employee_id <> to_employee_id),
  FOREIGN KEY (from_employee_id, company_id) REFERENCES employees (id, company_id),
  FOREIGN KEY (to_employee_id, company_id) REFERENCES employees (id, company_id)
);

CREATE TABLE notifications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid NOT NULL,
  user_id uuid NOT NULL,
  type text NOT NULL,
  payload jsonb NOT NULL DEFAULT '{}',
  read_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (user_id, company_id) REFERENCES users (id, company_id)
);
CREATE INDEX ON notifications (user_id, read_at);

CREATE TABLE audit_logs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id uuid REFERENCES companies,
  actor_user_id uuid REFERENCES users,
  action text NOT NULL,
  entity text NOT NULL,
  entity_id uuid,
  details jsonb NOT NULL DEFAULT '{}',
  created_at timestamptz NOT NULL DEFAULT now()
);
