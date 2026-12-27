import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.sql.*;
import java.util.*;
import java.util.function.Consumer;

/** Yetkili hesabıyla marka, parfüm ve nota bağlantılarını düzenler. */
final class KatalogYetkilisi extends VBox {
    private String oturumSifresi;
    private final Label durum=MagazaSekmeleri.bilgi();
    KatalogYetkilisi(){super(10);setPadding(new Insets(18));giris();}

    private <T> void yetkiliIs(KatalogSQL.Is<T> is, Consumer<T> tamam){
        String sifre=oturumSifresi;
        MagazaSekmeleri.calistir(this,durum,()->{
            try(var c=KatalogSQL.baglan("parfum_yetkili",sifre)){return is.yap(c);}
        },tamam);
    }
    private void giris(){
        oturumSifresi=null;durum.setText("");
        var ad=MagazaSekmeleri.alan("Kullanıcı adı");ad.setMaxWidth(320);ad.setText("eren");
        var parola=new PasswordField();parola.setMaxWidth(320);
        var gir=MagazaSekmeleri.dugme("Giriş yap",()->{
            String kullanici=ad.getText().strip(), sifre=parola.getText();
            if(!("eren".equalsIgnoreCase(kullanici) || "parfum_yetkili".equals(kullanici)) || sifre.isEmpty()){durum.setText("Yetkili kullanıcı adı ve şifresini gir.");return;}
            parola.clear();
            MagazaSekmeleri.calistir(this,durum,()->{
                try(var c=KatalogSQL.baglan("parfum_yetkili",sifre)){
                    var hak=KatalogSQL.liste(c,"""
                        SELECT current_user='parfum_yetkili' AND
                        has_column_privilege(current_user,'public.parfumler','parfum_adi','INSERT') AND
                        has_column_privilege(current_user,'public.parfumler','parfum_adi','UPDATE')
                        """,r->r.getBoolean(1));
                    if(!hak.get(0))throw new SQLException("Katalog düzenleme izni bulunamadı.");
                    return true;
                }catch(SQLException e){
                    if("28P01".equals(e.getSQLState())) throw new SQLException("Kullanıcı adı veya şifre hatalı.");
                    throw e;
                }
            },ok->{oturumSifresi=sifre;menu();});
        });
        parola.setOnAction(e->gir.fire());
        getChildren().setAll(MagazaSekmeleri.baslik("Yetkili girişi"),new Label("Kullanıcı adı"),ad,
            new Label("Şifre"),parola,gir,
            MagazaSekmeleri.dugme("Şifremi değiştir", () -> {
                parola.clear();
                SifreDegistirme.ac(getScene().getWindow(), "parfum_yetkili", durum);
            }),durum);
    }
    private void menu(){
        durum.setText("");
        getChildren().setAll(MagazaSekmeleri.baslik("Yetkili paneli"),
            MagazaSekmeleri.dugme("Parfüm ekle",()->formAc(null)),
            MagazaSekmeleri.dugme("Parfüm düzenle / sil",this::urunBul),
            MagazaSekmeleri.dugme("Marka yönetimi",this::markaYonetimi),
            MagazaSekmeleri.dugme("Stok girişi",this::stokGirisi),
            MagazaSekmeleri.dugme("Çıkış yap",this::giris),durum);
    }
    private void urunBul(){
        durum.setText("");
        var arama=MagazaSekmeleri.alan("Marka veya parfüm adı");var liste=new ListView<KatalogSQL.Secim>();
        var ara=MagazaSekmeleri.dugme("Ara",()->{
            String s=arama.getText().strip();if(s.isEmpty()){durum.setText("Bir arama sözcüğü gir.");return;}
            yetkiliIs(c->KatalogSQL.urunAra(c,s),l->{liste.getItems().setAll(l);durum.setText(l.size()+" sonuç gösteriliyor (en fazla 100).");});
        });
        arama.setOnAction(e->ara.fire());
        var ac=MagazaSekmeleri.dugme("Seçili parfümü aç",()->{
            var p=liste.getSelectionModel().getSelectedItem();
            if(p==null){durum.setText("Listeden bir parfüm seç.");return;}formAc(p.id());
        });
        var sil=MagazaSekmeleri.dugme("Seçili parfümü sil",()->{
            var p=liste.getSelectionModel().getSelectedItem();
            if(p==null){durum.setText("Listeden bir parfüm seç.");return;}
            if(!MagazaSekmeleri.silOnayi(p.ad()))return;
            yetkiliIs(c->{KatalogSQL.parfumSil(c,p.id());return true;},ok->{
                liste.getItems().remove(p);durum.setText("Parfüm silindi.");});
        });
        getChildren().setAll(MagazaSekmeleri.baslik("Parfüm düzenle / sil"),new HBox(8,arama,ara),liste,
            new HBox(8,ac,sil,MagazaSekmeleri.dugme("Panele dön",this::menu)),durum);
    }
    /** Markaları listeler; ekleme, ad değiştirme ve silme yapar. */
    private void markaYonetimi(){
        durum.setText("");
        var liste=new ListView<KatalogSQL.Secim>();var ad=MagazaSekmeleri.alan("Marka adı");
        var suz=MagazaSekmeleri.alan("Markalarda ara");
        var tumu=new ArrayList<KatalogSQL.Secim>();var tr=Locale.forLanguageTag("tr-TR");
        Runnable goster=()->{
            String s=suz.getText().strip().toLowerCase(tr);
            liste.getItems().setAll(tumu.stream().filter(m->m.ad().toLowerCase(tr).contains(s)).toList());
        };
        suz.textProperty().addListener((o,a,b)->goster.run());
        liste.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(b!=null)ad.setText(b.ad());});
        Consumer<List<KatalogSQL.Secim>> doldur=l->{tumu.clear();tumu.addAll(l);goster.run();};
        var ekle=MagazaSekmeleri.dugme("Yeni marka ekle",()->{
            String s=markaAdi(ad);if(s==null)return;
            if(tumu.stream().anyMatch(m->m.ad().equalsIgnoreCase(s))){durum.setText("Bu adda bir marka zaten var.");return;}
            yetkiliIs(c->{KatalogSQL.islem(c,db->KatalogSQL.markaEkle(db,s));c.setAutoCommit(true);return KatalogSQL.markalar(c);},
                l->{doldur.accept(l);ad.clear();durum.setText("Marka eklendi.");});
        });
        var guncelle=MagazaSekmeleri.dugme("Adını değiştir",()->{
            var m=liste.getSelectionModel().getSelectedItem();if(m==null){durum.setText("Listeden bir marka seç.");return;}
            String s=markaAdi(ad);if(s==null)return;
            yetkiliIs(c->{KatalogSQL.markaGuncelle(c,m.id(),s);c.setAutoCommit(true);return KatalogSQL.markalar(c);},
                l->{doldur.accept(l);ad.clear();durum.setText("Marka güncellendi.");});
        });
        var sil=MagazaSekmeleri.dugme("Seçili markayı sil",()->{
            var m=liste.getSelectionModel().getSelectedItem();if(m==null){durum.setText("Listeden bir marka seç.");return;}
            if(!MagazaSekmeleri.silOnayi(m.ad()))return;
            yetkiliIs(c->{KatalogSQL.markaSil(c,m.id());c.setAutoCommit(true);return KatalogSQL.markalar(c);},
                l->{doldur.accept(l);ad.clear();durum.setText("Marka silindi.");});
        });
        getChildren().setAll(MagazaSekmeleri.baslik("Marka yönetimi"),suz,liste,ad,
            new HBox(8,ekle,guncelle,sil,MagazaSekmeleri.dugme("Panele dön",this::menu)),durum);
        yetkiliIs(KatalogSQL::markalar,doldur);
    }
    private String markaAdi(TextField alan){
        String s=alan.getText().strip();
        if(s.isEmpty()||s.codePointCount(0,s.length())>100){durum.setText("Marka adı 1–100 karakter olmalı.");return null;}
        return s;
    }
    private static Integer tamSayi(String s){
        try{int n=Integer.parseInt(s.strip());return n>=1?n:null;}catch(NumberFormatException e){return null;}
    }
    private void stokGirisi(){
        durum.setText("");
        var arama=MagazaSekmeleri.alan("Marka veya parfüm adı");var liste=new ListView<KatalogSQL.Secim>();
        var adet=MagazaSekmeleri.alan("Eklenecek adet");adet.setMaxWidth(160);
        var ara=MagazaSekmeleri.dugme("Ara",()->{
            String s=arama.getText().strip();if(s.isEmpty()){durum.setText("Bir arama sözcüğü gir.");return;}
            yetkiliIs(c->KatalogSQL.stokAra(c,s),l->{liste.getItems().setAll(l);durum.setText(l.size()+" sonuç gösteriliyor (en fazla 100).");});
        });
        arama.setOnAction(e->ara.fire());
        var ekle=MagazaSekmeleri.dugme("Stok ekle",()->{
            var p=liste.getSelectionModel().getSelectedItem();
            if(p==null){durum.setText("Listeden bir parfüm seç.");return;}
            Integer n=tamSayi(adet.getText());
            if(n==null){durum.setText("Pozitif bir tam adet gir.");return;}
            String s=arama.getText().strip();
            yetkiliIs(c->{KatalogSQL.stokGirisi(c,p.id(),n);return KatalogSQL.stokAra(c,s);},
                l->{liste.getItems().setAll(l);adet.clear();durum.setText("Stok güncellendi.");});
        });
        getChildren().setAll(MagazaSekmeleri.baslik("Stok girişi"),new HBox(8,arama,ara),liste,
            new HBox(8,adet,ekle,MagazaSekmeleri.dugme("Panele dön",this::menu)),durum);
    }
    private record Veriler(List<KatalogSQL.Secim> markalar,List<String> cinsiyet,KatalogSQL.Form urun){}
    private void formAc(Integer id){
        yetkiliIs(c->new Veriler(KatalogSQL.markalar(c),KatalogSQL.liste(c,
            "SELECT DISTINCT cinsiyet FROM public.parfumler WHERE cinsiyet IS NOT NULL AND trim(cinsiyet)<>'' ORDER BY 1",
            r->r.getString(1)),id==null?null:KatalogSQL.oku(c,id)),v->form(id,v.markalar(),v.cinsiyet(),v.urun()));
    }
    private static TextField metin(String deger){var f=new TextField(deger);f.setMaxWidth(Double.MAX_VALUE);return f;}
    private static TextField coklu(List<String> v){return metin(String.join("; ",v));}
    private static List<String> ayir(TextField alan){
        var liste=new ArrayList<String>();var tek=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for(String parca:alan.getText().split(";")){
            String s=parca.strip();if(!s.isEmpty()&&tek.add(s))liste.add(s);
        }
        return List.copyOf(liste);
    }
    void form(Integer id,List<KatalogSQL.Secim> markalar,List<String> cinsiyetler,KatalogSQL.Form eski){
        var f=eski==null?new KatalogSQL.Form(0,"","","","",List.of(),List.of(),List.of(),List.of(),List.of(),List.of()):eski;
        var marka=new ComboBox<KatalogSQL.Secim>();marka.getItems().setAll(markalar);marka.setPromptText("Marka seç");
        markalar.stream().filter(m->m.id()==f.marka()).findFirst().ifPresent(marka::setValue);
        var yeniMarka=MagazaSekmeleri.dugme("Yeni marka ekle",()->{
            var dialog=new TextInputDialog();dialog.setTitle("Marka ekle");dialog.setHeaderText("Yeni marka adı");
            dialog.showAndWait().map(String::strip).filter(s->!s.isEmpty()).ifPresent(s->{
                if(s.codePointCount(0,s.length())>100){durum.setText("Marka adı en fazla 100 karakter olabilir.");return;}
                record Markalar(int id,List<KatalogSQL.Secim> liste){}
                yetkiliIs(c->KatalogSQL.islem(c,db->new Markalar(KatalogSQL.markaEkle(db,s),KatalogSQL.markalar(db))),m->{
                    marka.getItems().setAll(m.liste());m.liste().stream().filter(x->x.id()==m.id()).findFirst().ifPresent(marka::setValue);
                    durum.setText("Marka seçildi.");
                });
            });
        });
        var ad=metin(f.ad());var cinsiyet=new ComboBox<String>();cinsiyet.getItems().setAll(cinsiyetler);
        if(cinsiyet.getItems().isEmpty())cinsiyet.getItems().addAll("Kadın","Erkek","Unisex");
        cinsiyet.setValue(f.cinsiyet().isBlank()?null:f.cinsiyet());cinsiyet.setPromptText("Cinsiyet seç");
        var ana=metin(f.ana());var ikinci=metin(f.ikincil());var ust=coklu(f.ust());var orta=coklu(f.orta());
        var alt=coklu(f.alt());var mevsim=coklu(f.mevsim());var zaman=coklu(f.zaman());var karakter=coklu(f.karakter());
        MagazaSekmeleri.harfleSec(marka);MagazaSekmeleri.harfleSec(cinsiyet);
        var g=new GridPane();g.setHgap(16);g.setVgap(9);
        var etiket=new ColumnConstraints();etiket.setMinWidth(145);
        var girdi=new ColumnConstraints();girdi.setHgrow(Priority.ALWAYS);g.getColumnConstraints().addAll(etiket,girdi);
        g.addRow(0,new Label("Marka"),new HBox(8,marka,yeniMarka));g.addRow(1,new Label("Parfüm adı"),ad);
        g.addRow(2,new Label("Cinsiyet"),cinsiyet);g.addRow(3,new Label("Ana koku ailesi"),ana);
        g.addRow(4,new Label("İkincil koku ailesi"),ikinci);g.addRow(5,new Label("Üst notalar"),ust);
        g.addRow(6,new Label("Orta notalar"),orta);g.addRow(7,new Label("Alt notalar"),alt);
        g.addRow(8,new Label("Mevsimler"),mevsim);g.addRow(9,new Label("Kullanım zamanları"),zaman);
        g.addRow(10,new Label("Koku karakterleri"),karakter);
        var kaydet=MagazaSekmeleri.dugme("Kaydet",()->{
            if(marka.getValue()==null||ad.getText().isBlank()){durum.setText("Marka seç ve parfüm adını yaz.");return;}
            if(!ana.getText().isBlank()&&ana.getText().strip().equalsIgnoreCase(ikinci.getText().strip())){
                durum.setText("İki aile farklı olmalı.");return;
            }
            if(ana.getText().isBlank()&&!ikinci.getText().isBlank()){durum.setText("Önce ana aileyi gir.");return;}
            if(id==null && cinsiyet.getValue()==null){durum.setText("Cinsiyet seç.");return;}
            var yeni=new KatalogSQL.Form(marka.getValue().id(),ad.getText().strip(),cinsiyet.getValue(),
                ana.getText().strip(),ikinci.getText().strip(),ayir(ust),ayir(orta),ayir(alt),ayir(mevsim),ayir(zaman),ayir(karakter));
            yetkiliIs(c->KatalogSQL.kaydet(c,id,eski,yeni),no->{menu();durum.setText("Parfüm kaydedildi. Ürün numarası "+no);});
        });
        var govde=new VBox(10,MagazaSekmeleri.baslik(id==null?"Parfüm ekle":"Parfüm düzenle"),
            new Label("Birden çok değeri noktalı virgülle ayır. Notaları istediğin sırada gir."),g,
            new HBox(8,kaydet,MagazaSekmeleri.dugme("Vazgeç",this::menu)));
        govde.setPadding(new Insets(4));var kaydir=MagazaSekmeleri.kaydir(govde);VBox.setVgrow(kaydir,Priority.ALWAYS);
        getChildren().setAll(kaydir,durum);
    }
}
