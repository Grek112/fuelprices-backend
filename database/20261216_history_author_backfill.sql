\set ON_ERROR_STOP on
\if :{?admin_name}
\else
\set admin_name AdminTest
\endif
BEGIN;
SET LOCAL lock_timeout = '10s';
LOCK TABLE public.app_users, public.price_history IN SHARE ROW EXCLUSIVE MODE;
CREATE TEMP TABLE selected_admin ON COMMIT DROP AS
SELECT id, username FROM public.app_users
WHERE role = 'ADMIN' AND lower(username) = lower(:'admin_name');
DO $$
BEGIN
    IF (SELECT count(*) FROM selected_admin) <> 1 THEN
        RAISE EXCEPTION 'Exactly one existing ADMIN username is required';
    END IF;
END $$;
-- Administrative assignment of legacy records, not evidence of original authorship.
-- Keep a separate audit trail of every record whose original author was NULL.
CREATE TABLE IF NOT EXISTS public.price_history_author_backfill (
    history_id bigint PRIMARY KEY,
    assigned_user_id bigint NOT NULL,
    assigned_username text NOT NULL,
    assigned_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reason text NOT NULL
);
CREATE TEMP TABLE missing_authors ON COMMIT DROP AS
SELECT id FROM public.price_history WHERE submitted_by_user_id IS NULL;
INSERT INTO public.price_history_author_backfill
    (history_id, assigned_user_id, assigned_username, reason)
SELECT m.id, a.id, a.username, 'Legacy record: original author unknown; administrative assignment'
FROM missing_authors m CROSS JOIN selected_admin a;
UPDATE public.price_history h
SET submitted_by_user_id = a.id
FROM selected_admin a, missing_authors m
WHERE h.id = m.id AND h.submitted_by_user_id IS NULL;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.price_history WHERE submitted_by_user_id IS NULL) THEN
        RAISE EXCEPTION 'Unassigned history rows remain';
    END IF;
END $$;
SELECT username AS assigned_admin FROM selected_admin;
SELECT count(*) AS assigned_rows FROM missing_authors;
SELECT count(*) AS historical_rows_without_author
FROM public.price_history WHERE submitted_by_user_id IS NULL;
COMMIT;
