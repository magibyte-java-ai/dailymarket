-- =====================================================================
-- V4: allow GitHub sign-in (Spring Boot backend supports Google + GitHub).
-- The original CHECK was unnamed, so it is found by its definition.
-- =====================================================================
DO $$
DECLARE c text;
BEGIN
  SELECT conname INTO c
    FROM pg_constraint
   WHERE conrelid = 'user_social_logins'::regclass AND contype = 'c'
     AND pg_get_constraintdef(oid) LIKE '%provider%';
  IF c IS NOT NULL THEN
    EXECUTE format('ALTER TABLE user_social_logins DROP CONSTRAINT %I', c);
  END IF;
END $$;

ALTER TABLE user_social_logins
  ADD CONSTRAINT chk_user_social_logins_provider
  CHECK (provider IN ('google','github','facebook','apple'));
