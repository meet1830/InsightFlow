ALTER TABLE membership
    DROP CONSTRAINT membership_email_key,
    DROP CONSTRAINT membership_issuer_subject_key;

CREATE UNIQUE INDEX active_email ON membership (email) WHERE active;
CREATE UNIQUE INDEX active_identity ON membership (issuer, subject) WHERE active;
