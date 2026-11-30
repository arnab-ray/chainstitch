CREATE TABLE workflow (
  id            UUID PRIMARY KEY,
  workflow_type VARCHAR(255) NOT NULL,
  status        VARCHAR(32)  NOT NULL,
  input_json    TEXT NOT NULL,
  output_json   TEXT,
  error         TEXT,
  attempt       INT NOT NULL DEFAULT 0,
  version       INT NOT NULL DEFAULT 0,
  next_retry_at TIMESTAMP,
  owner         VARCHAR(128),
  lease_until   TIMESTAMP,
  created_at    TIMESTAMP NOT NULL,
  timeout_at    TIMESTAMP NOT NULL,
  updated_at    TIMESTAMP NOT NULL
);
CREATE INDEX idx_workflow_poll ON workflow(status, next_retry_at, lease_until);

CREATE TABLE step_checkpoint (
  workflow_id UUID NOT NULL REFERENCES workflow(id),
  step_id     VARCHAR(255) NOT NULL,
  seq         INT NOT NULL,
  status      VARCHAR(32) NOT NULL,
  output_json TEXT,
  error       TEXT,
  attempt     INT NOT NULL DEFAULT 0,
  updated_at  TIMESTAMP NOT NULL,
  PRIMARY KEY (workflow_id, step_id)
);

CREATE TABLE signal (
  id              UUID PRIMARY KEY,
  workflow_id     UUID NOT NULL REFERENCES workflow(id),
  signal_name     VARCHAR(255) NOT NULL,
  payload_json    TEXT,
  seq             BIGINT NOT NULL,
  status          VARCHAR(32) NOT NULL,
  idempotency_key VARCHAR(255),
  created_at      TIMESTAMP NOT NULL,
  processed_at    TIMESTAMP,
  CONSTRAINT uq_signal_idem UNIQUE (workflow_id, idempotency_key)
);
