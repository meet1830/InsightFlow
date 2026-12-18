CREATE TABLE glossary_embedding (
    metric varchar(64) NOT NULL,
    revision integer NOT NULL,
    model varchar(128) NOT NULL,
    dimensions integer NOT NULL,
    embedding vector NOT NULL,
    CHECK (vector_dims(embedding) = dimensions AND vector_norm(embedding) > 0),
    PRIMARY KEY (metric, revision, model, dimensions),
    FOREIGN KEY (metric, revision) REFERENCES glossary_revision(metric, revision)
);
