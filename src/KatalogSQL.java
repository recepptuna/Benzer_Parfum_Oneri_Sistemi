import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

/** Parfüm kataloğu, müşteri ve satış işlemlerini PostgreSQL üzerinde yürütür. */
final class KatalogSQL {
    private KatalogSQL() {}
    record Secim(int id, String ad) { public String toString() { return ad; } }
    record Musteri(int id, String ad, String soyad, String telefon, String posta) {
        public String toString() {
            String iletisim = telefon == null || telefon.isBlank() ? "" : " · " + telefon;
            return ad + " " + soyad + iletisim + "  (#" + id + ")";
        }
    }
    record Gecmis(int urun, String satir) { public String toString() { return satir; } }
    record Kalem(Secim urun, int adet, BigDecimal fiyat) {
        public String toString() { return urun + " · " + adet + " × " + fiyat + " TL"; }
    }
    record Form(int marka, String ad, String cinsiyet, String ana, String ikincil,
                List<String> ust, List<String> orta, List<String> alt,
                List<String> mevsim, List<String> zaman, List<String> karakter) {}
    interface Oku<T> { T satir(ResultSet r) throws SQLException; }
    interface Is<T> { T yap(Connection c) throws SQLException; }

    static final String CALISAN_HESABI = "parfum_calisan";
    private static volatile String personelParolasi;

    /** Parolayı PostgreSQL doğruladıktan sonra uygulama oturumunu başlatır. */
    static void personelGirisi(String sifre) throws SQLException {
        if (sifre == null || sifre.isEmpty()) throw new SQLException("Çalışan şifresini gir.");
        try (Connection c = baglan(CALISAN_HESABI, sifre)) {
            if (!c.isValid(5)) throw new SQLException("PostgreSQL bağlantısı doğrulanamadı.");
        } catch (SQLException e) {
            if ("28P01".equals(e.getSQLState())) throw new SQLException("Çalışan şifresi hatalı.");
            throw e;
        }
        personelParolasi = sifre;
    }

    /** Mevcut parolayı doğrular ve yalnızca bağlanılan hesabın parolasını değiştirir. */
    static void sifreDegistir(String hesap, String mevcut, char[] yeni) throws SQLException {
        try {
            if (!(CALISAN_HESABI.equals(hesap) || "parfum_yetkili".equals(hesap))) {
                throw new SQLException("Geçersiz uygulama hesabı.");
            }
            if (mevcut.isEmpty() || yeni.length == 0) throw new SQLException("Şifre alanlarını doldur.");
            try (Connection c = baglan(hesap, mevcut)) {
                c.unwrap(org.postgresql.PGConnection.class).alterUserPassword(hesap, yeni, "scram-sha-256");
            } catch (SQLException e) {
                if ("28P01".equals(e.getSQLState())) throw new SQLException("Mevcut şifre hatalı.");
                throw new SQLException("Şifre değiştirilemedi. PostgreSQL bağlantısını ve hesap ayarını kontrol et.", e.getSQLState());
            }
        } finally {
            Arrays.fill(yeni, (char) 0);
        }
    }

    static void oturumuKapat() { personelParolasi = null; }

    static Connection baglan(String kullanici, String sifre) throws SQLException {
        String url = System.getenv().getOrDefault("PARFUM_DB_URL", "jdbc:postgresql://localhost:5432/parfum_projesi");
        Properties ayarlar = new Properties();
        ayarlar.setProperty("user", kullanici);
        ayarlar.setProperty("password", sifre);
        ayarlar.setProperty("requireAuth", "scram-sha-256,md5,password");
        ayarlar.setProperty("connectTimeout", "5");
        ayarlar.setProperty("socketTimeout", "40");
        return DriverManager.getConnection(url, ayarlar);
    }
    static <T> T personel(Is<T> is) throws SQLException {
        String sifre = personelParolasi;
        if (sifre == null) throw new SQLException("Önce çalışan girişi yap.");
        try (Connection c = baglan(CALISAN_HESABI, sifre)) { return is.yap(c); }
    }
    static <T> T islem(Connection c, Is<T> is) throws SQLException {
        c.setAutoCommit(false);
        try {
            T sonuc = is.yap(c);
            c.commit();
            return sonuc;
        } catch (SQLException | RuntimeException e) {
            c.rollback();
            throw e;
        }
    }
    static PreparedStatement hazirla(Connection c, String sql, Object... args) throws SQLException {
        PreparedStatement p = c.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
        return p;
    }
    static <T> List<T> liste(Connection c, String sql, Oku<T> oku, Object... args) throws SQLException {
        try (var p = hazirla(c, sql, args); var r = p.executeQuery()) {
            List<T> liste = new ArrayList<>();
            while (r.next()) liste.add(oku.satir(r));
            return liste;
        }
    }
    static int kimlik(Connection c, String sql, Object... args) throws SQLException {
        var ids = liste(c, sql, r -> r.getInt(1), args);
        if (ids.isEmpty()) throw new SQLException("Beklenen kayıt bulunamadı.");
        return ids.get(0);
    }
    static void yaz(Connection c, String sql, Object... args) throws SQLException {
        try (var p = hazirla(c, sql, args)) { p.executeUpdate(); }
    }
    static Secim secim(ResultSet r) throws SQLException { return new Secim(r.getInt(1), r.getString(2)); }
    static List<Secim> markalar(Connection c) throws SQLException {
        return liste(c, "SELECT marka_id,marka_adi FROM public.markalar ORDER BY marka_adi", KatalogSQL::secim);
    }
    static int markaEkle(Connection c, String ad) throws SQLException {
        var ayni = liste(c,"SELECT marka_id FROM public.markalar WHERE lower(marka_adi)=lower(?) ORDER BY marka_id LIMIT 1", r -> r.getInt(1), ad);
        if (!ayni.isEmpty()) return ayni.get(0);
        yaz(c,"INSERT INTO public.markalar(marka_adi) VALUES (?) ON CONFLICT (marka_adi) DO NOTHING", ad);
        return kimlik(c,"SELECT marka_id FROM public.markalar WHERE marka_adi=?",ad);
    }
    /** Markanın adını değiştirir; aynı ad başka markadaysa reddeder. */
    static void markaGuncelle(Connection c, int id, String ad) throws SQLException {
        islem(c, db -> {
            if (!liste(db,"SELECT marka_id FROM public.markalar WHERE lower(marka_adi)=lower(?) AND marka_id<>?",r->r.getInt(1),ad,id).isEmpty())
                throw new SQLException("Bu adda bir marka zaten var.");
            kimlik(db,"UPDATE public.markalar SET marka_adi=? WHERE marka_id=? RETURNING marka_id",ad,id);
            return null;
        });
    }
    static void markaSil(Connection c, int id) throws SQLException {
        sil(c,"Bu markaya bağlı parfüm var, marka silinemez.",
            db->kimlik(db,"DELETE FROM public.markalar WHERE marka_id=? RETURNING marka_id",id));
    }
    /** Parfümü nota, aile, mevsim, zaman ve karakter bağlantılarıyla birlikte siler; satışı varsa hiçbirini silmez. */
    static void parfumSil(Connection c, int id) throws SQLException {
        sil(c,"Bu parfümün satış kaydı var, silinemez.",db->{
            for (Sozluk s:Sozluk.values()) yaz(db,"DELETE FROM "+s.bag+" WHERE parfum_id=?",id);
            return kimlik(db,"DELETE FROM public.parfumler WHERE parfum_id=? RETURNING parfum_id",id);
        });
    }
    static void musteriGuncelle(Connection c, int id, String ad, String soyad, String telefon, String posta) throws SQLException {
        islem(c,db->kimlik(db,"UPDATE public.musteriler SET ad=?,soyad=?,telefon=?,e_posta=? WHERE musteri_id=? RETURNING musteri_id",
            ad,soyad,telefon,posta,id));
    }
    static void musteriSil(Connection c, int id) throws SQLException {
        sil(c,"Bu müşterinin satış kaydı var, silinemez.",
            db->kimlik(db,"DELETE FROM public.musteriler WHERE musteri_id=? RETURNING musteri_id",id));
    }
    /** Silmeyi tek işlemde yapar; yabancı anahtar engelini (23503) okunur mesaja çevirir. */
    private static void sil(Connection c, String bagliMesaji, Is<Integer> is) throws SQLException {
        try { islem(c,is); }
        catch (SQLException e) {
            if ("23503".equals(e.getSQLState())) throw new SQLException(bagliMesaji,e.getSQLState(),e);
            throw e;
        }
    }
    static List<Secim> urunAra(Connection c, String metin) throws SQLException {
        return liste(c, """
            SELECT p.parfum_id, m.marka_adi || ' · ' || p.parfum_adi || '  (#' || p.parfum_id || ')'
            FROM public.parfumler p JOIN public.markalar m USING (marka_id)
            WHERE strpos(lower(m.marka_adi || ' ' || p.parfum_adi),lower(?))>0
            ORDER BY m.marka_adi,p.parfum_adi,p.parfum_id LIMIT 100
            """, KatalogSQL::secim, metin);
    }
    static List<String> notaAra(Connection c, String metin, String katman) throws SQLException {
        return liste(c, """
            SELECT m.marka_adi || ' · ' || p.parfum_adi || ' — ' || n.nota_adi || ' (' || pn.katman || ')'
            FROM public.notalar n JOIN public.parfum_nota pn USING(nota_id)
            JOIN public.parfumler p USING(parfum_id) JOIN public.markalar m USING(marka_id)
            WHERE strpos(lower(n.nota_adi),lower(?))>0 AND (?='Tümü' OR pn.katman=?)
            ORDER BY m.marka_adi,p.parfum_adi,p.parfum_id,n.nota_adi,pn.sira_no LIMIT 200
            """,r->r.getString(1),metin,katman,katman);
    }
    /** Ana aile, ikincil aile, cinsiyet ve nota benzerliğiyle ilk beş parfümü getirir. */
    static List<Secim> benzer(Connection c, int id) throws SQLException {
        return liste(c, """
            WITH profil AS (
                SELECT p.parfum_id, p.marka_id, p.parfum_adi, p.cinsiyet,
                       ana.aile_id AS ana_id, ikincil.aile_id AS ikincil_id
                FROM public.parfumler p
                LEFT JOIN public.parfum_ailesi ana
                  ON ana.parfum_id = p.parfum_id AND ana.rol = 'Ana'
                LEFT JOIN public.parfum_ailesi ikincil
                  ON ikincil.parfum_id = p.parfum_id AND ikincil.rol = 'İkincil'
            ), hedef AS (
                SELECT * FROM profil WHERE parfum_id = ?
            ), hedef_notalari AS (
                SELECT n.nota_id, n.katman
                FROM public.parfum_nota n JOIN hedef h USING (parfum_id)
            ), nota_eslesme AS (
                -- Ortak nota aynı katmandaysa 1, farklı katmandaysa 0,5 sayılır.
                SELECT n.parfum_id, n.nota_id,
                       bool_or(h.nota_id IS NOT NULL) AS ortak,
                       CASE WHEN bool_or(n.katman = h.katman) THEN 1.0
                            WHEN bool_or(h.nota_id IS NOT NULL) THEN 0.5
                            ELSE 0 END AS agirlik
                FROM public.parfum_nota n
                LEFT JOIN hedef_notalari h USING (nota_id)
                GROUP BY n.parfum_id, n.nota_id
            ), nota_sayilari AS (
                SELECT parfum_id, count(*) AS aday_sayisi,
                       count(*) FILTER (WHERE ortak) AS ortak_sayisi,
                       sum(agirlik) AS ortak_puani
                FROM nota_eslesme
                GROUP BY parfum_id
            ), puanlar AS (
                SELECT a.*, CASE WHEN a.ana_id = h.ana_id THEN 30 ELSE 0 END
                       + CASE WHEN a.ikincil_id = h.ikincil_id THEN 20 ELSE 0 END
                       + CASE WHEN a.cinsiyet IN ('Kadın','Erkek','Unisex')
                               AND h.cinsiyet IN ('Kadın','Erkek','Unisex')
                               AND (a.cinsiyet = h.cinsiyet OR 'Unisex' IN (a.cinsiyet,h.cinsiyet))
                              THEN 20 ELSE 0 END
                       + coalesce(30.0 * n.ortak_puani / nullif(
                           n.aday_sayisi + (SELECT count(DISTINCT nota_id) FROM hedef_notalari)
                           - n.ortak_sayisi, 0), 0)
                         AS puan
                FROM profil a CROSS JOIN hedef h
                LEFT JOIN nota_sayilari n ON n.parfum_id = a.parfum_id
                WHERE a.parfum_id <> h.parfum_id
            )
            SELECT m.marka_adi, p.parfum_adi, p.cinsiyet, ana.aile_adi, ikincil.aile_adi, p.puan, p.parfum_id
            FROM puanlar p JOIN public.markalar m USING (marka_id)
            LEFT JOIN public.koku_aileleri ana ON ana.aile_id = p.ana_id
            LEFT JOIN public.koku_aileleri ikincil ON ikincil.aile_id = p.ikincil_id
            WHERE p.puan > 0
            ORDER BY p.puan DESC, m.marka_adi, p.parfum_adi, p.parfum_id
            LIMIT 5
            """, r -> {
                List<String> aciklama = new ArrayList<>();
                for (int sutun = 3; sutun <= 5; sutun++) {
                    String deger = r.getString(sutun);
                    if (deger != null && !deger.isBlank()) aciklama.add(deger);
                }
                String etiket = String.format(Locale.forLanguageTag("tr-TR"),
                        "%%%1$.2f benzerlik", r.getBigDecimal(6));
                aciklama.add(etiket);
                return new Secim(r.getInt(7), r.getString(1) + " · " + r.getString(2) + " — " + String.join(" · ", aciklama));
            }, id);
    }
    static String telefon(String s) { return s.replaceAll("[\\s()\\-]", ""); }
    static List<Musteri> musteriAra(Connection c,String s) throws SQLException {
        return liste(c,"""
            SELECT musteri_id,ad,soyad,telefon,e_posta FROM public.musteriler
            WHERE strpos(lower(concat_ws(' ',ad,soyad)),lower(?))>0
               OR (length(?)>0 AND strpos(regexp_replace(telefon,'[^0-9]','','g'),?)>0)
               OR strpos(lower(coalesce(e_posta,'')),lower(?))>0
            ORDER BY soyad,ad,musteri_id LIMIT 100
            """,r->new Musteri(r.getInt(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5)),
            s,s.replaceAll("\\D",""),s.replaceAll("\\D",""),s);
    }
    static List<Gecmis> gecmis(Connection c,int id) throws SQLException {
        return liste(c,"""
            SELECT p.parfum_id,to_char(s.satis_tarihi,'DD.MM.YYYY HH24:MI') || ' · ' || m.marka_adi
                 || ' · ' || p.parfum_adi || ' · ' || sk.adet || ' adet · ' || sk.birim_fiyat || ' TL/adet'
            FROM public.satislar s JOIN public.satis_kalemleri sk USING(satis_id)
            JOIN public.parfumler p USING(parfum_id) JOIN public.markalar m USING(marka_id)
            WHERE s.musteri_id=? ORDER BY s.satis_tarihi DESC,s.satis_id DESC,sk.satis_kalemi_id
            """,r->new Gecmis(r.getInt(1),r.getString(2)),id);
    }
    static List<String> favori(Connection c,int id) throws SQLException {
        return liste(c,"""
            SELECT k.aile_adi || ' (' || sum(sk.adet) || ' adet)'
            FROM public.satislar s JOIN public.satis_kalemleri sk USING(satis_id)
            JOIN public.parfum_ailesi a USING(parfum_id) JOIN public.koku_aileleri k USING(aile_id)
            WHERE s.musteri_id=? AND a.rol='Ana'
            GROUP BY k.aile_id,k.aile_adi ORDER BY sum(sk.adet) DESC,k.aile_adi LIMIT 3
            """,r->r.getString(1),id);
    }
    /** Satışı ve kalemlerini satis_tamamla prosedürüyle tek işlemde kaydeder; stok trigger'ı düşer. */
    static int satis(Connection c,int musteri,List<Kalem> sepet) throws SQLException {
        Integer[] urunler=new Integer[sepet.size()], adetler=new Integer[sepet.size()];
        BigDecimal[] fiyatlar=new BigDecimal[sepet.size()];
        for(int i=0;i<sepet.size();i++){
            urunler[i]=sepet.get(i).urun().id();adetler[i]=sepet.get(i).adet();fiyatlar[i]=sepet.get(i).fiyat();
        }
        try{
            return islem(c,db->kimlik(db,"CALL public.satis_tamamla(?, ?::integer[], ?::integer[], ?::numeric[], NULL)",
                musteri,db.createArrayOf("integer",urunler),db.createArrayOf("integer",adetler),db.createArrayOf("numeric",fiyatlar)));
        }catch(SQLException e){throw sunucuMesaji(e);}
    }
    /** Yetkili hesabıyla stok_girisi prosedürünü çağırır. */
    static void stokGirisi(Connection c,int parfum,int adet) throws SQLException {
        try{
            islem(c,db->{yaz(db,"CALL public.stok_girisi(?,?)",parfum,adet);return null;});
        }catch(SQLException e){throw sunucuMesaji(e);}
    }
    /** Arama sonucunu güncel stokla birlikte listeler. */
    static List<Secim> stokAra(Connection c,String metin) throws SQLException {
        return liste(c,"""
            SELECT p.parfum_id, m.marka_adi || ' · ' || p.parfum_adi || '  (#' || p.parfum_id || ')  — stok: ' || p.stok
            FROM public.parfumler p JOIN public.markalar m USING (marka_id)
            WHERE strpos(lower(m.marka_adi || ' ' || p.parfum_adi),lower(?))>0
            ORDER BY m.marka_adi,p.parfum_adi,p.parfum_id LIMIT 100
            """,KatalogSQL::secim,metin);
    }
    /** RAISE EXCEPTION ile gelen okunur mesajı (ör. "Yetersiz stok…") ekrana taşır. */
    static SQLException sunucuMesaji(SQLException e) {
        if(e instanceof org.postgresql.util.PSQLException p && p.getServerErrorMessage()!=null && "P0001".equals(p.getSQLState()))
            return new SQLException(p.getServerErrorMessage().getMessage(),p.getSQLState(),e);
        return e;
    }
    /** Düzenleme formunu bağlantı tablolarındaki güncel değerlerle doldurur. */
    static Form oku(Connection c,int id) throws SQLException {
        String sql="SELECT marka_id,parfum_adi,cinsiyet FROM public.parfumler WHERE parfum_id=?";
        try(var p=hazirla(c,sql,id);var r=p.executeQuery()){
            if(!r.next()) throw new SQLException("Parfüm bulunamadı.");
            Map<String,String> aile=new HashMap<>();
            for(var a:liste(c,"SELECT rol,aile_adi FROM public.parfum_ailesi JOIN public.koku_aileleri USING(aile_id) WHERE parfum_id=?",
                    x->Map.entry(x.getString(1),x.getString(2)),id)) aile.put(a.getKey(),a.getValue());
            Map<String,List<String>> kat=new HashMap<>();
            for(var n:liste(c,"SELECT katman,nota_adi FROM public.parfum_nota JOIN public.notalar USING(nota_id) WHERE parfum_id=? ORDER BY sira_no,nota_id",
                    x->Map.entry(x.getString(1),x.getString(2)),id)) kat.computeIfAbsent(n.getKey(),k->new ArrayList<>()).add(n.getValue());
            return new Form(r.getInt(1),r.getString(2),Objects.toString(r.getString(3),""),
                aile.getOrDefault("Ana",""),aile.getOrDefault("İkincil",""),kat.getOrDefault("Üst",List.of()),
                kat.getOrDefault("Orta",List.of()),kat.getOrDefault("Alt",List.of()),
                degerler(c,id,Sozluk.MEVSIM),degerler(c,id,Sozluk.ZAMAN),degerler(c,id,Sozluk.KARAKTER));
        }
    }
    enum Sozluk {
        MEVSIM("mevsimler","mevsim","mevsim"), ZAMAN("kullanim_zamanlari","zaman","kullanim_zamani"),
        KARAKTER("koku_karakterleri","karakter","karakter"), AILE("koku_aileleri","aile","ailesi"), NOTA("notalar","nota","nota");
        final String tablo,id,ad,bag;
        Sozluk(String t,String kok,String b){tablo="public."+t;id=kok+"_id";ad=kok+"_adi";bag="public.parfum_"+b;}
    }
    static List<String> degerler(Connection c,int parfum,Sozluk s) throws SQLException {
        return liste(c,"SELECT "+s.ad+" FROM "+s.bag+" JOIN "+s.tablo+" USING("+s.id+") WHERE parfum_id=? ORDER BY "+s.ad,
                r->r.getString(1),parfum);
    }
    static int degerId(Connection c,Sozluk s,String ad) throws SQLException {
        var ids=liste(c,"SELECT "+s.id+" FROM "+s.tablo+" WHERE lower("+s.ad+")=lower(?) ORDER BY "+s.id+" LIMIT 1",r->r.getInt(1),ad);
        if(!ids.isEmpty()) return ids.get(0);
        yaz(c,"INSERT INTO "+s.tablo+"("+s.ad+") VALUES (?) ON CONFLICT ("+s.ad+") DO NOTHING",ad);
        return kimlik(c,"SELECT "+s.id+" FROM "+s.tablo+" WHERE "+s.ad+"=?",ad);
    }
    static void bagla(Connection c,int id,Sozluk s,List<String> adlar) throws SQLException {
        for(String ad:adlar) yaz(c,"INSERT INTO "+s.bag+"(parfum_id,"+s.id+") VALUES (?,?)",id,degerId(c,s,ad));
    }
    /** Ürün ve tüm bağlantıları tek işlemde kaydeder, çakışan düzenlemeyi bildirir. */
    static int kaydet(Connection c,Integer id,Form eski,Form f) throws SQLException {
        return islem(c,db->{
            // Aynı marka ve ad başka bir üründe varsa kaydetmez (veritabanında uq_parfum_marka_ad da engeller).
            if(!liste(db,"SELECT parfum_id FROM public.parfumler WHERE marka_id=? AND lower(trim(parfum_adi))=lower(trim(?)) AND parfum_id<>?",
                    r->r.getInt(1),f.marka(),f.ad(),id==null?0:id).isEmpty())
                throw new SQLException("Bu markada aynı adlı parfüm zaten var.");
            int urun;
            if(id==null) {
                urun=kimlik(db,"INSERT INTO public.parfumler(marka_id,parfum_adi,cinsiyet) VALUES (?,?,?) RETURNING parfum_id",
                    f.marka(),f.ad(),f.cinsiyet());
            } else {
                urun=kimlik(db,"SELECT parfum_id FROM public.parfumler WHERE parfum_id=? FOR UPDATE",id);
                if(!oku(db,urun).equals(eski)) throw new SQLException("Ürün değişmiş. Yeniden açıp güncel bilgileri kontrol et.");
                yaz(db,"UPDATE public.parfumler SET marka_id=?,parfum_adi=?,cinsiyet=? WHERE parfum_id=?",f.marka(),f.ad(),f.cinsiyet(),urun);
                for(Sozluk s:Sozluk.values()) yaz(db,"DELETE FROM "+s.bag+" WHERE parfum_id=?",urun);
            }
            for(var rol:List.of(Map.entry("Ana",f.ana()),Map.entry("İkincil",f.ikincil())))
                if(!rol.getValue().isBlank()) yaz(db,"INSERT INTO public.parfum_ailesi(parfum_id,aile_id,rol) VALUES (?,?,?)",
                    urun,degerId(db,Sozluk.AILE,rol.getValue()),rol.getKey());
            for(var kat:List.of(Map.entry("Üst",f.ust()),Map.entry("Orta",f.orta()),Map.entry("Alt",f.alt()))){
                int sira=0;
                for(String nota:kat.getValue()) yaz(db,"INSERT INTO public.parfum_nota(parfum_id,nota_id,katman,sira_no) VALUES (?,?,?,?)",
                    urun,degerId(db,Sozluk.NOTA,nota),kat.getKey(),++sira);
            }
            bagla(db,urun,Sozluk.MEVSIM,f.mevsim()); bagla(db,urun,Sozluk.ZAMAN,f.zaman()); bagla(db,urun,Sozluk.KARAKTER,f.karakter());
            return urun;
        });
    }
}
