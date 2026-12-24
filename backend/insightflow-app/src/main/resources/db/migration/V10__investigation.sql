-- Null state identifies pre-lifecycle history, including genuinely unconfirmed submissions.
ALTER TABLE answer_history
    ADD COLUMN run_state text CHECK (run_state IN
      ('QUEUED','RUNNING','CANCELLING','COMPLETED','FAILED','CANCELLED','INTERRUPTED','TIMED_OUT')),
    ADD COLUMN stage text,
    ADD COLUMN revision bigint NOT NULL DEFAULT 0;

CREATE INDEX unfinished_investigations ON answer_history (run_state)
    WHERE run_state IN ('QUEUED','RUNNING','CANCELLING');
