-- =====================================================================
-- DailyMarket DM 2.0: create the 14 service databases and their roles.
-- Run as a superuser (or a role with CREATEDB + CREATEROLE) with psql:
--   psql -U postgres -f database/create_databases.sql
-- Then apply each database's migrations with Flyway
-- (locations: database/common + database/<service>) or simply run
--   .\database\setup.ps1          which does all of this, generates role
--                                  passwords and applies the migrations.
-- Requires PostgreSQL 17+.
--
-- Per service <svc>:
--   dm_<svc>      owner role: owns the schema, used only for migrations
--   dm_<svc>_app  runtime role used by the Spring Boot service (DML only)
-- Roles are created without passwords; set them afterwards, e.g.
--   ALTER ROLE dm_order_app PASSWORD '…';   (store it in your secrets manager)
-- =====================================================================
\set ON_ERROR_STOP on

SELECT format('CREATE ROLE %I LOGIN', r)
  FROM unnest(ARRAY[
    'dm_identity','dm_customer','dm_catalog','dm_content','dm_pricing','dm_inventory','dm_order',
    'dm_payment','dm_loyalty','dm_delivery','dm_review','dm_care','dm_notification','dm_audit',
    'dm_identity_app','dm_customer_app','dm_catalog_app','dm_content_app','dm_pricing_app','dm_inventory_app','dm_order_app',
    'dm_payment_app','dm_loyalty_app','dm_delivery_app','dm_review_app','dm_care_app','dm_notification_app','dm_audit_app']) AS r
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) \gexec

-- Runtime roles fail fast instead of piling up connections.
SELECT format('ALTER ROLE %I SET statement_timeout = %L', r, '5s')                    FROM unnest(ARRAY['dm_identity_app','dm_customer_app','dm_catalog_app','dm_content_app','dm_pricing_app','dm_inventory_app','dm_order_app','dm_payment_app','dm_loyalty_app','dm_delivery_app','dm_review_app','dm_care_app','dm_notification_app','dm_audit_app']) AS r \gexec
SELECT format('ALTER ROLE %I SET lock_timeout = %L', r, '2s')                         FROM unnest(ARRAY['dm_identity_app','dm_customer_app','dm_catalog_app','dm_content_app','dm_pricing_app','dm_inventory_app','dm_order_app','dm_payment_app','dm_loyalty_app','dm_delivery_app','dm_review_app','dm_care_app','dm_notification_app','dm_audit_app']) AS r \gexec
SELECT format('ALTER ROLE %I SET idle_in_transaction_session_timeout = %L', r, '30s') FROM unnest(ARRAY['dm_identity_app','dm_customer_app','dm_catalog_app','dm_content_app','dm_pricing_app','dm_inventory_app','dm_order_app','dm_payment_app','dm_loyalty_app','dm_delivery_app','dm_review_app','dm_care_app','dm_notification_app','dm_audit_app']) AS r \gexec

-- One database per service, owned by its owner role, UTF-8.
CREATE DATABASE dm_identity     OWNER dm_identity     ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_customer     OWNER dm_customer     ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_catalog      OWNER dm_catalog      ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_content      OWNER dm_content      ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_pricing      OWNER dm_pricing      ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_inventory    OWNER dm_inventory    ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_order        OWNER dm_order        ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_payment      OWNER dm_payment      ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_loyalty      OWNER dm_loyalty      ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_delivery     OWNER dm_delivery     ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_review       OWNER dm_review       ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_care         OWNER dm_care         ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_notification OWNER dm_notification ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE dm_audit        OWNER dm_audit        ENCODING 'UTF8' TEMPLATE template0;

-- Only the service's own roles may connect to its database.
SELECT format('REVOKE ALL ON DATABASE %I FROM PUBLIC; GRANT CONNECT, TEMPORARY ON DATABASE %I TO %I;', d, d, d || '_app')
  FROM unnest(ARRAY['dm_identity','dm_customer','dm_catalog','dm_content','dm_pricing','dm_inventory','dm_order',
                    'dm_payment','dm_loyalty','dm_delivery','dm_review','dm_care','dm_notification','dm_audit']) AS d \gexec

-- Extensions (pgcrypto, citext, pg_trgm, btree_gist) are created by each database's
-- first migration, common/V1__platform.sql. All four are "trusted", so the owner role can create them.
-- After migrating, give the runtime role its privileges (run inside each database as its owner):
--   SELECT apply_app_grants('dm_<svc>_app');
