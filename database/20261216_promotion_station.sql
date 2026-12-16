BEGIN;
ALTER TABLE public.promotions
    ADD COLUMN IF NOT EXISTS station_id bigint REFERENCES public.stations(id);
CREATE INDEX IF NOT EXISTS idx_promotions_station_id ON public.promotions(station_id);
COMMIT;
