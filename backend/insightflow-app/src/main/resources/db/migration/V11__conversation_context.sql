-- A retry points to the same immutable input as the failed attempt. Edit starts fresh.
ALTER TABLE answer_history
    ADD COLUMN reply_to integer CHECK (reply_to > 0 AND reply_to < version),
    ADD COLUMN conversation_context json,
    ADD FOREIGN KEY (conversation_id, reply_to) REFERENCES answer_history(conversation_id, version);
