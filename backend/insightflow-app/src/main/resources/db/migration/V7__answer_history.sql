DROP TRIGGER retire_answer ON membership;
DROP FUNCTION discard_retired_answer();

ALTER TABLE current_answer RENAME TO answer_history;
ALTER TABLE answer_history
    DROP CONSTRAINT current_answer_pkey,
    DROP CONSTRAINT current_answer_owner_id_fkey,
    ADD FOREIGN KEY (owner_id) REFERENCES membership(id) ON DELETE RESTRICT,
    ADD COLUMN position_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ADD COLUMN question text,
    ADD COLUMN answer_type text,
    ADD COLUMN saved_at timestamptz;

-- V5 stored no save time. Preserve the existing JSON and bookmarked answer ID.
UPDATE answer_history
SET question = snapshot ->> 'question',
    answer_type = coalesce(snapshot ->> 'type', 'TABLE');

ALTER TABLE answer_history
    ALTER COLUMN question SET NOT NULL,
    ALTER COLUMN answer_type SET NOT NULL,
    ALTER COLUMN saved_at SET DEFAULT clock_timestamp();

CREATE INDEX answer_history_owner_position ON answer_history (owner_id, position_id DESC);
