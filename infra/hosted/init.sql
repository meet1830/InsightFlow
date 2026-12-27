-- Only on a fresh volume. Precreate roles so fixture setup skips demo passwords.
\set ON_ERROR_STOP on
\getenv app APP_PASSWORD
\getenv reader READER_PASSWORD
\getenv identity IDENTITY_PASSWORD
CREATE ROLE insightflow_app LOGIN PASSWORD :'app';
CREATE ROLE analytics_reader LOGIN PASSWORD :'reader';
CREATE ROLE keycloak LOGIN PASSWORD :'identity';
CREATE DATABASE keycloak OWNER keycloak;
REVOKE ALL ON DATABASE keycloak FROM PUBLIC;
REVOKE ALL ON DATABASE postgres FROM PUBLIC;
REVOKE ALL ON DATABASE template1 FROM PUBLIC;
\i /fixtures/setup.sql
