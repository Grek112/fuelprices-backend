BEGIN;
LOCK TABLE public.promotions IN SHARE ROW EXCLUSIVE MODE;
CREATE TABLE IF NOT EXISTS public.promotion_stations (
    promotion_id bigint NOT NULL REFERENCES public.promotions(id) ON DELETE CASCADE,
    station_id bigint NOT NULL REFERENCES public.stations(id),
    PRIMARY KEY (promotion_id, station_id)
);
CREATE INDEX IF NOT EXISTS idx_promotion_stations_station_id ON public.promotion_stations(station_id);
-- Preserve previously assigned stations; NULL represented a network-wide offer.
INSERT INTO public.promotion_stations(promotion_id, station_id)
SELECT id, station_id FROM public.promotions WHERE station_id IS NOT NULL
ON CONFLICT DO NOTHING;
COMMIT;
