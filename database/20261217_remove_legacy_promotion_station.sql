-- Make promotion_stations the sole stored promotion-to-station association.
-- Run after 20261216_promotion_stations.sql, with backend stopped.
BEGIN;
SET LOCAL lock_timeout = '10s';
LOCK TABLE public.promotions, public.promotion_stations IN ACCESS EXCLUSIVE MODE;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='public' AND table_name='promotions' AND column_name='station_id') THEN
        -- Do not silently change a scope if the old and new representations disagree.
        IF EXISTS (
            SELECT 1 FROM public.promotions p
            WHERE p.station_id IS NOT NULL
              AND EXISTS (SELECT 1 FROM public.promotion_stations ps
                          WHERE ps.promotion_id=p.id AND ps.station_id<>p.station_id)
        ) THEN
            RAISE EXCEPTION 'Conflicting legacy promotion scope; no changes committed';
        END IF;
        INSERT INTO public.promotion_stations(promotion_id, station_id)
        SELECT id, station_id FROM public.promotions WHERE station_id IS NOT NULL
        ON CONFLICT (promotion_id, station_id) DO NOTHING;
        IF EXISTS (SELECT 1 FROM public.promotions p WHERE p.station_id IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM public.promotion_stations ps
                            WHERE ps.promotion_id=p.id AND ps.station_id=p.station_id)) THEN
            RAISE EXCEPTION 'Legacy association not preserved';
        END IF;
        -- No CASCADE: unexpected external dependencies abort the transaction.
        ALTER TABLE public.promotions DROP COLUMN station_id RESTRICT;
    END IF;
END $$;
SELECT count(*) AS promotions FROM public.promotions;
SELECT count(*) AS station_links FROM public.promotion_stations;
SELECT count(*) AS legacy_column_remaining FROM information_schema.columns
WHERE table_schema='public' AND table_name='promotions' AND column_name='station_id';
COMMIT;
