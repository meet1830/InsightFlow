ALTER TABLE analyses DROP CONSTRAINT analyses_id_fkey;
CREATE SEQUENCE analysis_ids;
SELECT setval('analysis_ids', COALESCE(MAX(id), 0) + 1, false) FROM analyses;
