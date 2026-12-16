-- Optional promotion images, without changing existing promotions.
BEGIN;
ALTER TABLE public.promotions ADD COLUMN IF NOT EXISTS image_data bytea;
COMMIT;
