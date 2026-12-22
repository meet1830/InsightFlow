CREATE TABLE conversation (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES membership(id) ON DELETE RESTRICT,
    latest_version integer NOT NULL CHECK (latest_version > 0),
    UNIQUE (owner_id, id)
);

-- A pre-versioning answer keeps its public URL and becomes version one.
INSERT INTO conversation (id, owner_id, latest_version)
SELECT answer_id, owner_id, 1 FROM answer_history;

ALTER TABLE answer_history
    ADD COLUMN conversation_id uuid,
    ADD COLUMN version integer NOT NULL DEFAULT 1 CHECK (version > 0),
    ADD COLUMN message text,
    ALTER COLUMN snapshot DROP NOT NULL;

UPDATE answer_history SET conversation_id = answer_id;

ALTER TABLE answer_history
    ALTER COLUMN conversation_id SET NOT NULL,
    ADD FOREIGN KEY (owner_id, conversation_id) REFERENCES conversation(owner_id, id),
    ADD UNIQUE (conversation_id, version);
