-- A claimed email cannot establish ownership of an unused admission.
UPDATE membership SET active = false
WHERE subject IS NULL AND bootstrap IS NULL AND active;

-- Login must also find retired identities. F003 could have several per person.
CREATE INDEX membership_identity_history ON membership (issuer, subject);
