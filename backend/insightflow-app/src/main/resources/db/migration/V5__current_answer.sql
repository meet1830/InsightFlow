CREATE TABLE current_answer (
    owner_id uuid PRIMARY KEY REFERENCES membership(id) ON DELETE CASCADE,
    answer_id uuid UNIQUE NOT NULL,
    snapshot json NOT NULL
);

-- Account removal retires the membership without deleting its identity.
CREATE FUNCTION discard_retired_answer() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM current_answer WHERE owner_id = NEW.id;
    RETURN NEW;
END;
$$;

CREATE TRIGGER retire_answer AFTER UPDATE OF active ON membership
    FOR EACH ROW WHEN (OLD.active AND NOT NEW.active)
    EXECUTE FUNCTION discard_retired_answer();
