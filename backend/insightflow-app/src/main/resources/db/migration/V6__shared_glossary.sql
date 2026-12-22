ALTER TABLE membership ADD COLUMN alias_number bigint GENERATED ALWAYS AS IDENTITY UNIQUE;

CREATE TABLE glossary_term (
    id uuid PRIMARY KEY,
    term varchar(160) NOT NULL,
    definition text NOT NULL,
    editor varchar(40) NOT NULL,
    changed_at timestamptz NOT NULL,
    version bigint NOT NULL
);

CREATE UNIQUE INDEX glossary_term_name ON glossary_term (lower(term));
