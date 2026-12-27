import java.sql.*;
import java.util.*;

final class KatalogDeposu {
    record Urun(int id, String ad, String marka, String cinsiyet, List<String> ust, List<String> orta,
                List<String> alt, String mevsim, String zaman, String anaAile, String ikincilAile,
                String karakter, int stok) {
        @Override public String toString() { return marka + " · " + ad; }
    }

    /** Çok değerli alanları ayrı ayrı toplar, böylece notalar eşleşme sayısıyla çoğalmaz. */
    private static final String KATALOG = """
        SELECT p.parfum_id, p.parfum_adi, m.marka_adi, p.cinsiyet,
               n.ust, n.orta, n.alt, s.mevsim, z.zaman, a.ana, a.ikincil, k.karakter, p.stok
        FROM public.parfumler p JOIN public.markalar m USING (marka_id)
        LEFT JOIN (
            SELECT pn.parfum_id,
                array_agg(nota_adi ORDER BY sira_no, nota_id) FILTER (WHERE katman='Üst') AS ust,
                array_agg(nota_adi ORDER BY sira_no, nota_id) FILTER (WHERE katman='Orta') AS orta,
                array_agg(nota_adi ORDER BY sira_no, nota_id) FILTER (WHERE katman='Alt') AS alt
            FROM public.parfum_nota pn JOIN public.notalar USING (nota_id) GROUP BY pn.parfum_id
        ) n USING (parfum_id)
        LEFT JOIN (
            SELECT parfum_id, string_agg(mevsim_adi, ', ' ORDER BY mevsim_id) AS mevsim
            FROM public.parfum_mevsim JOIN public.mevsimler USING (mevsim_id) GROUP BY parfum_id
        ) s USING (parfum_id)
        LEFT JOIN (
            SELECT parfum_id, string_agg(zaman_adi, ', ' ORDER BY zaman_id) AS zaman
            FROM public.parfum_kullanim_zamani JOIN public.kullanim_zamanlari USING (zaman_id) GROUP BY parfum_id
        ) z USING (parfum_id)
        LEFT JOIN (
            SELECT parfum_id, max(aile_adi) FILTER (WHERE rol='Ana') AS ana,
                   max(aile_adi) FILTER (WHERE rol='İkincil') AS ikincil
            FROM public.parfum_ailesi JOIN public.koku_aileleri USING (aile_id) GROUP BY parfum_id
        ) a USING (parfum_id)
        LEFT JOIN (
            SELECT parfum_id, string_agg(karakter_adi, ', ' ORDER BY karakter_adi) AS karakter
            FROM public.parfum_karakter JOIN public.koku_karakterleri USING (karakter_id) GROUP BY parfum_id
        ) k USING (parfum_id)
        ORDER BY m.marka_adi, p.parfum_adi, p.parfum_id
        """;

    /** Kataloğu tek bir salt okunur işlemde alır ve bağlantıyı kapatır. */
    static List<Urun> oku() throws SQLException {
        return KatalogSQL.personel(baglanti -> {
            baglanti.setReadOnly(true);
            baglanti.setAutoCommit(false);
            try (PreparedStatement sorgu = baglanti.prepareStatement(KATALOG)) {
                sorgu.setFetchSize(512);
                try (ResultSet satir = sorgu.executeQuery()) {
                    List<Urun> urunler = new ArrayList<>();
                    while (satir.next()) {
                        urunler.add(new Urun(satir.getInt(1), satir.getString(2), satir.getString(3),
                                satir.getString(4), notalar(satir, 5), notalar(satir, 6), notalar(satir, 7),
                                satir.getString(8), satir.getString(9), satir.getString(10), satir.getString(11),
                                satir.getString(12), satir.getInt(13)));
                    }
                    return urunler;
                }
            }
        });
    }

    private static List<String> notalar(ResultSet satir, int sutun) throws SQLException {
        java.sql.Array dizi = satir.getArray(sutun);
        if (dizi == null) return List.of();
        try {
            return List.of((String[]) dizi.getArray());
        } finally {
            dizi.free();
        }
    }
}
