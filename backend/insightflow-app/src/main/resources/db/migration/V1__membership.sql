CREATE TABLE membership (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email text UNIQUE NOT NULL,
    issuer text,
    subject text,
    active boolean NOT NULL DEFAULT true,
    -- Only the original configured administrator gets TRUE. Other rows leave this NULL.
    bootstrap boolean UNIQUE CHECK (bootstrap),
    administrator boolean NOT NULL DEFAULT false,
    analyst boolean NOT NULL DEFAULT false,
    UNIQUE (issuer, subject),
    CHECK ((issuer IS NULL) = (subject IS NULL)),
    CHECK (email = lower(trim(email)) AND email <> '')
);
