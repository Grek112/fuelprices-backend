\set ON_ERROR_STOP on
\if :{?admin_name}
\else
\set admin_name AdminTest
\endif
\if :{?seed_all}
\else
\set seed_all false
\endif
BEGIN;
SET LOCAL lock_timeout = '10s';
LOCK TABLE public.app_users, public.stations, public.fuel_types, public.station_fuels, public.current_prices, public.price_history IN SHARE ROW EXCLUSIVE MODE;
ALTER TABLE public.station_fuels ADD COLUMN IF NOT EXISTS active boolean NOT NULL DEFAULT true;
ALTER TABLE public.current_prices ADD COLUMN IF NOT EXISTS is_demo boolean NOT NULL DEFAULT false;
ALTER TABLE public.price_history ADD COLUMN IF NOT EXISTS is_demo boolean NOT NULL DEFAULT false;
CREATE TEMP TABLE seed_admin ON COMMIT DROP AS
SELECT id, username FROM public.app_users WHERE role='ADMIN' AND lower(username)=lower(:'admin_name');
DO $$
BEGIN
 IF (SELECT count(*) FROM seed_admin) <> 1 THEN
   RAISE EXCEPTION 'Choose exactly one existing ADMIN username using -v admin_name=...';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM public.station_fuels sf JOIN public.stations s ON s.id=sf.station_id
 JOIN public.fuel_types ft ON ft.id=sf.fuel_type_id
 WHERE sf.id=124 AND s.id=10 AND lower(s.name)='straujupite deglava' AND lower(s.address) LIKE 'jenotu iela 19%' AND ft.code='PETROL_98') THEN
   RAISE EXCEPTION 'Target offer does not match the audited station; no changes committed';
 END IF;
END $$;
-- Keep the erroneous historical offer and all linked rows, but hide it from active offers and prices.
UPDATE public.station_fuels SET active=false WHERE id=124 AND active=true;
DO $$
BEGIN
 IF (SELECT array_agg(ft.code::text ORDER BY ft.code::text) FROM public.station_fuels sf JOIN public.fuel_types ft ON ft.id=sf.fuel_type_id WHERE sf.station_id=10 AND sf.active) IS DISTINCT FROM ARRAY['DIESEL','PETROL_95']::text[] THEN
   RAISE EXCEPTION 'Unexpected active assortment at Straujupite Deglava';
 END IF;
END $$;
-- Synthetic test prices, NOT verified retail prices. Default: missing offers only.
-- Explicit seed_all=true also replaces existing active prices with marked demo updates.
CREATE TEMP TABLE seed_values ON COMMIT DROP AS
SELECT sf.id AS station_fuel_id,
  round((CASE ft.code
   WHEN 'LPG' THEN 0.650 + random()*0.200
   WHEN 'CNG' THEN 1.100 + random()*0.450
   WHEN 'E85' THEN 1.050 + random()*0.350
   WHEN 'PETROL_95' THEN 1.480 + random()*0.220
   WHEN 'PETROL_98' THEN 1.650 + random()*0.220
   WHEN 'DIESEL' THEN 1.550 + random()*0.250
   ELSE 1.700 + random()*0.300 END)::numeric, 3) AS price,
  cp.price AS previous_price,
  CURRENT_TIMESTAMP::timestamp AS recorded_at
FROM public.station_fuels sf JOIN public.fuel_types ft ON ft.id=sf.fuel_type_id
LEFT JOIN public.current_prices cp ON cp.station_fuel_id=sf.id
WHERE sf.active AND (cp.id IS NULL OR (:'seed_all'::boolean AND NOT cp.is_demo));
INSERT INTO public.current_prices(station_fuel_id,price,updated_at,is_demo)
SELECT station_fuel_id,price,recorded_at,true FROM seed_values
ON CONFLICT (station_fuel_id) DO UPDATE SET price=EXCLUDED.price, updated_at=EXCLUDED.updated_at, is_demo=true;
INSERT INTO public.price_history(station_fuel_id,price,previous_price,recorded_at,submitted_by_user_id,is_demo)
SELECT v.station_fuel_id,v.price,v.previous_price,v.recorded_at,a.id,true FROM seed_values v CROSS JOIN seed_admin a;
SELECT username AS demo_author FROM seed_admin;
SELECT count(*) AS new_demo_prices FROM seed_values;
SELECT count(*) AS active_offers, count(cp.id) AS active_with_price,
 count(*) FILTER (WHERE cp.id IS NULL) AS active_without_price
FROM public.station_fuels sf LEFT JOIN public.current_prices cp ON cp.station_fuel_id=sf.id WHERE sf.active;
SELECT ft.code, sf.display_name, cp.price FROM public.station_fuels sf JOIN public.fuel_types ft ON ft.id=sf.fuel_type_id
LEFT JOIN public.current_prices cp ON cp.station_fuel_id=sf.id WHERE sf.station_id=10 AND sf.active ORDER BY ft.code;
SELECT count(*) AS historical_rows_without_author FROM public.price_history WHERE submitted_by_user_id IS NULL;
COMMIT;
