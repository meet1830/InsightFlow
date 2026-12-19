EXECUTE IMMEDIATE (SELECT 'ALTER TABLE analyses DROP CONSTRAINT ' || constraint_name
 FROM information_schema.table_constraints WHERE table_name='ANALYSES' AND constraint_type='FOREIGN KEY');
CREATE SEQUENCE analysis_ids;
EXECUTE IMMEDIATE (SELECT 'ALTER SEQUENCE analysis_ids RESTART WITH ' || (COALESCE(MAX(id),0)+1) FROM analyses);
