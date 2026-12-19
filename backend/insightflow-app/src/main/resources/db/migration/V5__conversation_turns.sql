ALTER TABLE analyses ADD COLUMN conversation_id bigint REFERENCES conversations(id);
ALTER TABLE analyses ADD COLUMN turn_number integer;
ALTER TABLE analyses ADD COLUMN question text;
UPDATE analyses SET conversation_id=id, turn_number=1,
    question=(SELECT title FROM conversations WHERE conversations.id=analyses.id);
ALTER TABLE analyses ALTER COLUMN conversation_id SET NOT NULL;
ALTER TABLE analyses ALTER COLUMN turn_number SET NOT NULL;
ALTER TABLE analyses ALTER COLUMN question SET NOT NULL;
ALTER TABLE analyses ADD CONSTRAINT conversation_turn UNIQUE(conversation_id, turn_number);
