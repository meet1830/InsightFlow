ALTER TABLE answer_history ADD COLUMN glossary_decision text
    CHECK (glossary_decision IN ('USE_ONCE', 'ADD', 'REPLACE'));
