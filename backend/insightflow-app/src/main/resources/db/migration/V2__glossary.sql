CREATE TABLE glossary_revision (
    metric varchar(64) NOT NULL,
    revision integer NOT NULL,
    content text NOT NULL,
    PRIMARY KEY (metric, revision)
);
