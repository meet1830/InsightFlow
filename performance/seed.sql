-- Load only into the disposable F025 project, after OIDC enrollment.
BEGIN;
CREATE TEMP TABLE examples ON COMMIT DROP AS
SELECT m.id AS owner_id, md5(m.id::text || ':' || n)::uuid AS id,
       split_part(m.email,'@',1) || ' sample ' || n || ' turn ' AS prefix,
       CASE n WHEN 1 THEN 5 WHEN 2 THEN 50 ELSE 1 END AS depth, n
FROM membership m CROSS JOIN generate_series(1,1000) AS n
WHERE m.email = :'email';
INSERT INTO conversation (id,owner_id,latest_version)
SELECT id,owner_id,depth FROM examples ON CONFLICT DO NOTHING;

WITH turns AS (
 SELECT owner_id,id,v,prefix || v AS question,n,depth
 FROM examples CROSS JOIN LATERAL generate_series(1,depth) v
)
INSERT INTO answer_history
(owner_id,answer_id,conversation_id,version,reply_to,question,answer_type,run_state,snapshot)
SELECT owner_id,gen_random_uuid(),id,v,nullif(v-1,0),question,'TABLE','COMPLETED',
 json_strip_nulls(json_build_object(
   'id',id,'question',question,'type','TABLE','definitions','[]'::json,
   'parameters','[]'::json,'assumptions','[]'::json,'truncated',false,
   'columns','[{"label":"region","jdbcType":12,"postgresType":"text"},
               {"label":"volume","jdbcType":4,"postgresType":"int4"}]'::json,
   'sql',CASE WHEN n=3 THEN 'SELECT ''Area'' || i AS region, i AS volume FROM generate_series(1,10000) i'
              ELSE 'SELECT * FROM (VALUES (''West'',100),(''East'',200)) AS totals(region,volume)' END,
   'rows',CASE WHEN n=3 THEN (SELECT json_agg(json_build_array('Area' || i,i::text) ORDER BY i)
                                FROM generate_series(1,10000) i)
               ELSE '[["West","100"],["East","200"]]'::json END,
   'chart',CASE WHEN v=depth AND n IN (1,2)
           THEN '{"dimension":0,"measure":1,"types":["BAR"],"reverseLine":false}'::json END))
FROM turns ORDER BY v ON CONFLICT (conversation_id,version) DO NOTHING;
COMMIT;
