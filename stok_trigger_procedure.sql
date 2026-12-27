-- BMT-311 Parfüm Projesi: stok, trigger ve stored procedure.
-- Çalıştırma (proje klasöründe):
--   psql -q -U postgres -d parfum_projesi -f stok_trigger_procedure.sql
-- Dosya tekrar çalıştırılabilir (mevcut nesneleri günceller).
\encoding UTF8
SET client_encoding = 'UTF8';

BEGIN;

-- 1) Stok sütunu: her parfüm 10 adetle başlar, 0'ın altına inemez.
ALTER TABLE public.parfumler ADD COLUMN IF NOT EXISTS stok integer NOT NULL DEFAULT 10;
ALTER TABLE public.parfumler DROP CONSTRAINT IF EXISTS ck_parfumler_stok;
ALTER TABLE public.parfumler ADD CONSTRAINT ck_parfumler_stok CHECK (stok >= 0);

-- 2) TRIGGER: satış kalemi eklenince stok düşer, yetmezse kayıt reddedilir.
CREATE OR REPLACE FUNCTION public.fn_satis_stok_dus() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE
    mevcut integer;
BEGIN
    SELECT stok INTO mevcut FROM public.parfumler WHERE parfum_id = NEW.parfum_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Parfüm bulunamadı (no %).', NEW.parfum_id;
    END IF;
    IF mevcut < NEW.adet THEN
        RAISE EXCEPTION 'Yetersiz stok: parfüm no %, mevcut %, istenen %.', NEW.parfum_id, mevcut, NEW.adet;
    END IF;
    UPDATE public.parfumler SET stok = stok - NEW.adet WHERE parfum_id = NEW.parfum_id;
    RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_satis_stok_dus ON public.satis_kalemleri;
CREATE TRIGGER trg_satis_stok_dus
    BEFORE INSERT ON public.satis_kalemleri
    FOR EACH ROW EXECUTE FUNCTION public.fn_satis_stok_dus();

-- 3) PROCEDURE satis_tamamla: satışı ve tüm kalemlerini tek işlemde kaydeder.
--    Herhangi bir kalem reddedilirse (ör. yetersiz stok) satışın tamamı geri alınır.
CREATE OR REPLACE PROCEDURE public.satis_tamamla(
    p_musteri_id integer,
    p_parfum_idler integer[],
    p_adetler integer[],
    p_fiyatlar numeric[],
    INOUT p_satis_id integer DEFAULT NULL)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE
    i integer;
BEGIN
    IF p_parfum_idler IS NULL OR coalesce(cardinality(p_parfum_idler), 0) = 0 THEN
        RAISE EXCEPTION 'Sepet boş.';
    END IF;
    IF cardinality(p_parfum_idler) <> coalesce(cardinality(p_adetler), 0)
       OR cardinality(p_parfum_idler) <> coalesce(cardinality(p_fiyatlar), 0) THEN
        RAISE EXCEPTION 'Sepet bilgileri tutarsız.';
    END IF;
    INSERT INTO public.satislar(musteri_id, satis_tarihi)
    VALUES (p_musteri_id, CURRENT_TIMESTAMP) RETURNING satis_id INTO p_satis_id;
    FOR i IN 1 .. cardinality(p_parfum_idler) LOOP
        INSERT INTO public.satis_kalemleri(satis_id, parfum_id, adet, birim_fiyat)
        VALUES (p_satis_id, p_parfum_idler[i], p_adetler[i], p_fiyatlar[i]);
    END LOOP;
END $$;

-- 4) PROCEDURE stok_girisi: yetkili hesabı stok ekler.
CREATE OR REPLACE PROCEDURE public.stok_girisi(p_parfum_id integer, p_adet integer)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
BEGIN
    IF p_adet IS NULL OR p_adet < 1 THEN
        RAISE EXCEPTION 'Adet 1 veya daha büyük olmalı.';
    END IF;
    UPDATE public.parfumler SET stok = stok + p_adet WHERE parfum_id = p_parfum_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Parfüm bulunamadı (no %).', p_parfum_id;
    END IF;
END $$;

-- 5) Yetkiler: satışı çalışan, stok girişini yetkili çalıştırabilir.
REVOKE ALL ON FUNCTION public.fn_satis_stok_dus() FROM PUBLIC;
REVOKE ALL ON PROCEDURE public.satis_tamamla(integer, integer[], integer[], numeric[], integer) FROM PUBLIC;
REVOKE ALL ON PROCEDURE public.stok_girisi(integer, integer) FROM PUBLIC;
GRANT EXECUTE ON PROCEDURE public.satis_tamamla(integer, integer[], integer[], numeric[], integer) TO parfum_calisan;
GRANT EXECUTE ON PROCEDURE public.stok_girisi(integer, integer) TO parfum_yetkili;

COMMIT;

-- Kontrol: parfüm sayısı, en düşük ve en yüksek stok.
SELECT count(*) AS parfum, min(stok) AS en_az_stok, max(stok) AS en_cok_stok FROM public.parfumler;
