\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
LOCK TABLE public.app_users, public.price_history IN ACCESS EXCLUSIVE MODE;
DO $$
DECLARE
    author_att smallint;
    user_att smallint;
    existing record;
BEGIN
    IF EXISTS (SELECT 1 FROM public.price_history h LEFT JOIN public.app_users u ON u.id=h.submitted_by_user_id WHERE u.id IS NULL) THEN
        RAISE EXCEPTION 'Missing or invalid history authors; no changes made';
    END IF;
    SELECT attnum INTO STRICT author_att FROM pg_attribute
    WHERE attrelid='public.price_history'::regclass AND attname='submitted_by_user_id' AND NOT attisdropped;
    SELECT attnum INTO STRICT user_att FROM pg_attribute
    WHERE attrelid='public.app_users'::regclass AND attname='id' AND NOT attisdropped;
    -- Replace only foreign keys on the author column pointing to app_users.id.
    FOR existing IN SELECT conname, confrelid, confkey FROM pg_constraint
        WHERE conrelid='public.price_history'::regclass AND contype='f' AND conkey=ARRAY[author_att]
    LOOP
        IF existing.confrelid <> 'public.app_users'::regclass OR existing.confkey <> ARRAY[user_att] THEN
            RAISE EXCEPTION 'Unexpected author foreign key: %', existing.conname;
        END IF;
        EXECUTE format('ALTER TABLE public.price_history DROP CONSTRAINT %I', existing.conname);
    END LOOP;
    ALTER TABLE public.price_history ALTER COLUMN submitted_by_user_id SET NOT NULL;
    ALTER TABLE public.price_history ADD CONSTRAINT price_history_author_fk
        FOREIGN KEY (submitted_by_user_id) REFERENCES public.app_users(id) ON DELETE RESTRICT;
END $$;
SELECT count(*) AS historical_rows_without_author FROM public.price_history WHERE submitted_by_user_id IS NULL;
SELECT is_nullable FROM information_schema.columns WHERE table_schema='public' AND table_name='price_history' AND column_name='submitted_by_user_id';
SELECT conname, pg_get_constraintdef(oid) AS definition FROM pg_constraint WHERE conrelid='public.price_history'::regclass AND conname='price_history_author_fk';
COMMIT;
