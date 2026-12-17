\set ON_ERROR_STOP on
BEGIN;
ALTER TABLE public.app_users ADD COLUMN IF NOT EXISTS is_deleted boolean NOT NULL DEFAULT false;
ALTER TABLE public.app_users ADD COLUMN IF NOT EXISTS deleted_at timestamp without time zone;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.app_users'::regclass
                   AND conname='app_users_deleted_state_check') THEN
        ALTER TABLE public.app_users ADD CONSTRAINT app_users_deleted_state_check
            CHECK (is_deleted = (deleted_at IS NOT NULL));
    END IF;
END $$;
SELECT count(*) FILTER (WHERE NOT is_deleted) AS active_accounts,
       count(*) FILTER (WHERE is_deleted) AS deleted_accounts,
       count(*) FILTER (WHERE NOT is_deleted AND role='ADMIN') AS active_admins
FROM public.app_users;
SELECT count(*) FILTER (WHERE submitted_by_user_id IS NULL) AS history_without_author
FROM public.price_history;
COMMIT;
