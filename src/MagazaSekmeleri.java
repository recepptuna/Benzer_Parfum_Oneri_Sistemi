import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.skin.ComboBoxListViewSkin;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** Mevcut katalog sekmesinin yanına müşteri, satış, arama ve yetkili ekranlarını ekler. */
public final class MagazaSekmeleri {
    private MagazaSekmeleri() {}

    public static Consumer<KatalogDeposu.Urun> ekle(TabPane sekmeler) {
        Tab yetkili = sekme("Yetkili Paneli", null);
        yetkili.setOnSelectionChanged(e ->
                yetkili.setContent(yetkili.isSelected() ? new KatalogYetkilisi() : null));
        var sec = new UrunSecici();
        var satis = sekme("Satış Yap", satisEkrani(sec));
        sekmeler.getTabs().addAll(satis, sekme("Müşteri Ara", musteriAra()),
            sekme("Müşteri Ekle", musteriEkle()), yetkili);
        return p -> {
            sekmeler.getSelectionModel().select(satis);
            if (sec.isDisabled()) return;
            var urun = new KatalogSQL.Secim(p.id(), p.toString() + "  (#" + p.id() + ")");
            sec.arama.setText(p.ad());
            sec.urun.getItems().setAll(urun);
            sec.urun.getSelectionModel().selectFirst();
        };
    }
    static Tab sekme(String baslik, Node ekran) {
        Tab tab=new Tab(baslik,ekran);
        tab.setClosable(false);
        return tab;
    }
    static VBox kutu(String ad) {
        VBox v=new VBox(10);
        v.setPadding(new Insets(20));
        v.getChildren().add(baslik(ad));
        return v;
    }
    static Label baslik(String ad) {
        Label l=new Label(ad); l.getStyleClass().add("app-title"); return l;
    }
    static TextField alan(String ipucu) {
        TextField f=new TextField(); f.setPromptText(ipucu); return f;
    }
    static Button dugme(String ad,Runnable is) {
        Button b=new Button(ad); b.setOnAction(e->is.run()); return b;
    }
    static Label bilgi() { Label l=new Label(); l.setWrapText(true);return l; }
    static ScrollPane kaydir(Node n) { ScrollPane s=new ScrollPane(n);s.setFitToWidth(true);return s; }
    static String zorunlu(String s,String ad) {
        if(s==null || s.isBlank()) throw new IllegalArgumentException(ad+" girilmeli.");
        return s.strip();
    }
    static String metin(TextField f) { return f.getText().strip(); }

    /** Veritabanı işlemini arka planda yürütür, aynı formda ikinci isteği önler. */
    static <T> void calistir(Node form,Label bilgi,Callable<T> is,Consumer<T> tamam) {
        if(form.isDisabled()) return;
        form.setDisable(true);bilgi.setText("İşlem sürüyor…");
        Task<T> t=new Task<>() { protected T call() throws Exception { return is.call(); } };
        t.setOnSucceeded(e->{form.setDisable(false);bilgi.setText("");tamam.accept(t.getValue());});
        t.setOnFailed(e->{form.setDisable(false);bilgi.setText("İşlem tamamlanamadı. "+t.getException().getMessage());});
        Thread t1=new Thread(t,"magaza-veritabani");t1.setDaemon(true);t1.start();
    }

    private static String sade(String s) {
        return java.text.Normalizer.normalize(s.replace('ı','i'),java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
    }
    /** Açılır kutuda yazılan harflerle başlayan ilk değere atlar; aynı harfe tekrar basınca sıradakine geçer. */
    static <T> void harfleSec(ComboBox<T> kutu) {
        var yazilan=new StringBuilder();long[] son={0};
        kutu.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            // "jo malone" yazarken boşluk listeyi açıp kapatmasın.
            if(e.getCode()==KeyCode.SPACE&&!yazilan.isEmpty()&&System.currentTimeMillis()-son[0]<1000)e.consume();
        });
        kutu.addEventHandler(KeyEvent.KEY_TYPED,e->{
            String harf=e.getCharacter();long simdi=System.currentTimeMillis();
            if(simdi-son[0]>=1000)yazilan.setLength(0);
            if(harf.isEmpty()||Character.isISOControl(harf.charAt(0))||e.isControlDown()!=e.isAltDown()
                    ||yazilan.isEmpty()&&harf.isBlank())return;
            son[0]=simdi;yazilan.append(sade(harf));
            String ara=yazilan.toString();
            boolean ayniHarf=ara.chars().distinct().count()==1;
            int n=kutu.getItems().size(),bas=ayniHarf?kutu.getSelectionModel().getSelectedIndex()+1:0;
            for(int k=0;k<n;k++){
                int i=(bas+k)%n;
                if(!sade(kutu.getItems().get(i).toString()).startsWith(ayniHarf?ara.substring(0,1):ara))continue;
                kutu.getSelectionModel().select(i);
                if(kutu.getSkin() instanceof ComboBoxListViewSkin<?> g&&g.getPopupContent() instanceof ListView<?> l)l.scrollTo(i);
                break;
            }
        });
    }

    /** Silmeden önce kullanıcıdan onay alır. */
    static boolean silOnayi(String ad) {
        var sil=new ButtonType("Sil",ButtonBar.ButtonData.OK_DONE);
        var vazgec=new ButtonType("Vazgeç",ButtonBar.ButtonData.CANCEL_CLOSE);
        var soru=new Alert(Alert.AlertType.CONFIRMATION,"Bu işlem geri alınamaz.",sil,vazgec);
        soru.setTitle("Silme onayı");soru.setHeaderText(ad+" silinsin mi?");
        return soru.showAndWait().filter(b->b==sil).isPresent();
    }

    static class UrunSecici extends VBox {
        final TextField arama=alan("Marka veya parfüm adı");
        final ComboBox<KatalogSQL.Secim> urun=new ComboBox<>();
        final Button bul=new Button("Parfüm ara");
        UrunSecici() {
            super(6); urun.setPromptText("Sonuçlardan bir parfüm seç"); urun.setMaxWidth(Double.MAX_VALUE);
            getChildren().addAll(new HBox(8,arama,bul),urun);
            arama.setOnAction(e->bul.fire());
            arama.textProperty().addListener((o,a,b)->urun.getItems().clear());
        }
        void bagla(Node form,Label durum) {
            bul.setOnAction(e->{
                String s=metin(arama);
                if(s.isEmpty()){durum.setText("Marka veya parfüm adı gir.");return;}
                calistir(form,durum,()->KatalogSQL.personel(c->KatalogSQL.urunAra(c,s)),liste->{
                    urun.getItems().setAll(liste);urun.getSelectionModel().selectFirst();
                    durum.setText(liste.isEmpty()?"Parfüm bulunamadı.":liste.size()+" sonuç gösteriliyor (en fazla 100).");
                });
            });
        }
    }

    /** Kayıt hatasını ilgili kutunun altında gösterir. */
    private static void alanUyarisi(VBox form, TextField alan, Label uyari, String mesaj) {
        form.getChildren().remove(uyari);
        form.getChildren().add(form.getChildren().indexOf(alan) + 1, uyari);
        uyari.setText(mesaj);
        alan.requestFocus();
    }

    static Node musteriEkle() { return musteriFormu(null, null); }

    /** eski null ise yeni müşteri ekler, değilse o müşteriyi günceller. */
    private static Node musteriFormu(KatalogSQL.Musteri eski, Consumer<KatalogSQL.Musteri> guncellendi) {
        var form = kutu(eski == null ? "Müşteri ekle" : "Müşteri düzenle");
        var ad = alan("Ad");
        var soyad = alan("Soyad");
        var tel = alan("Örn. 0532 123 45 67");
        var posta = alan("E-posta");
        var durum = bilgi();
        var uyari = bilgi();
        if (eski != null) {
            ad.setText(eski.ad()); soyad.setText(eski.soyad());
            tel.setText(Objects.toString(eski.telefon(), "")); posta.setText(Objects.toString(eski.posta(), ""));
        }
        var kaydet = dugme("Müşteriyi kaydet", () -> {
            form.getChildren().remove(uyari);
            durum.setText("");
            String isim = metin(ad);
            String soyisim = metin(soyad);
            String telefon = KatalogSQL.telefon(metin(tel));
            String ePosta = metin(posta);
            if (isim.isEmpty() || isim.codePointCount(0, isim.length()) > 50) {
                alanUyarisi(form, ad, uyari, isim.isEmpty() ? "Adını gir." : "Ad en fazla 50 karakter olabilir.");
                return;
            }
            if (soyisim.isEmpty() || soyisim.codePointCount(0, soyisim.length()) > 50) {
                alanUyarisi(form, soyad, uyari, soyisim.isEmpty() ? "Soyadını gir." : "Soyad en fazla 50 karakter olabilir.");
                return;
            }
            if (!metin(tel).isEmpty() && !telefon.matches("[+]?[0-9]{7,15}")) {
                alanUyarisi(form, tel, uyari, "Telefon 7–15 rakam içermeli. Bu alanı boş da bırakabilirsin.");
                return;
            }
            if (ePosta.codePointCount(0, ePosta.length()) > 254) {
                alanUyarisi(form, posta, uyari, "E-posta en fazla 254 karakter olabilir.");
                return;
            }
            if (eski != null) {
                var yeni = new KatalogSQL.Musteri(eski.id(), isim, soyisim,
                        telefon.isEmpty() ? null : telefon, ePosta.isEmpty() ? null : ePosta);
                calistir(form, durum, () -> KatalogSQL.personel(c -> {
                    KatalogSQL.musteriGuncelle(c, yeni.id(), yeni.ad(), yeni.soyad(), yeni.telefon(), yeni.posta());
                    return yeni;
                }), guncellendi);
                return;
            }
            calistir(form, durum, () -> KatalogSQL.personel(c -> KatalogSQL.kimlik(c,
                    "INSERT INTO public.musteriler(ad,soyad,telefon,e_posta) VALUES (?,?,?,?) RETURNING musteri_id",
                    isim, soyisim, telefon.isEmpty() ? null : telefon, ePosta.isEmpty() ? null : ePosta)), id -> {
                durum.setText("Müşteri kaydedildi. Müşteri numarası " + id);
                List.of(ad, soyad, tel, posta).forEach(TextField::clear);
            });
        });
        form.getChildren().addAll(new Label("Ad"), ad, new Label("Soyad"), soyad,
                new Label("Telefon (isteğe bağlı)"), tel, new Label("E-posta (isteğe bağlı)"), posta, kaydet, durum);
        form.setMaxWidth(540);
        return kaydir(form);
    }

    /** Satışta ve alışveriş geçmişinde aynı müşteri aramasını kullanır. */
    private static final class MusteriSecici extends VBox {
        final ComboBox<KatalogSQL.Musteri> kisiler = new ComboBox<>();
        MusteriSecici(VBox form, Label durum) {
            super(8);
            var arama = alan("Ad soyad, telefon veya e-posta");
            kisiler.setMaxWidth(Double.MAX_VALUE);
            kisiler.setPromptText("Müşteriyi seç");
            arama.textProperty().addListener((o, eski, yeni) -> {
                kisiler.getSelectionModel().clearSelection();
                kisiler.getItems().clear();
            });
            var ara = dugme("Müşteri ara", () -> {
                String s = metin(arama);
                if (s.isEmpty()) { durum.setText("Ad, telefon veya e-posta gir."); return; }
                calistir(form, durum, () -> KatalogSQL.personel(c -> KatalogSQL.musteriAra(c, s)), l -> {
                    kisiler.getSelectionModel().clearSelection();
                    kisiler.getItems().setAll(l);
                    if (l.isEmpty()) durum.setText("Müşteri bulunamadı.");
                    else kisiler.getSelectionModel().selectFirst();
                });
            });
            arama.setOnAction(e -> ara.fire());
            getChildren().addAll(new HBox(8, arama, ara), kisiler);
        }
    }

    private record Ozet(List<KatalogSQL.Gecmis> gecmis,List<String> aile) {}
    static Node musteriAra() {
        var v=kutu("Müşteri ara"); var durum=bilgi();
        var secici=new MusteriSecici(v,durum); var kisiler=secici.kisiler;
        var gecmis=new ListView<KatalogSQL.Gecmis>();gecmis.setPrefHeight(135);
        var aile=bilgi();var oneriler=new ListView<KatalogSQL.Secim>();oneriler.setPrefHeight(115);
        String[] sonMesaj={""}; // geçmiş yenilenince kaybolmasın diye saklanan bilgi
        Runnable yenile=()->{
            var kisi=kisiler.getValue();if(kisi==null)return;
            calistir(v,durum,()->KatalogSQL.personel(c->new Ozet(KatalogSQL.gecmis(c,kisi.id()),KatalogSQL.favori(c,kisi.id()))),o->{
                gecmis.getItems().setAll(o.gecmis());gecmis.getSelectionModel().selectFirst();
                aile.setText(o.aile().isEmpty()?"Tercih için henüz aile bilgili satış yok.":"En çok alınan koku aileleri · "+String.join(", ",o.aile()));
                if(o.gecmis().isEmpty())durum.setText("Müşteri bulundu. Henüz kayıtlı satışı yok.");
                if(!sonMesaj[0].isEmpty()){durum.setText(sonMesaj[0]);sonMesaj[0]="";}
            });
        };
        kisiler.valueProperty().addListener((o,a,b)->{
            gecmis.getItems().clear();oneriler.getItems().clear();aile.setText("");
            if(b!=null)yenile.run();
        });
        gecmis.getSelectionModel().selectedItemProperty().addListener((o,a,b)->oneriler.getItems().clear());
        var oner=dugme("Seçili alışverişteki parfüme göre öner",()->{
            var satir=gecmis.getSelectionModel().getSelectedItem();if(satir==null){durum.setText("Geçmişten bir parfüm seç.");return;}
            calistir(v,durum,()->KatalogSQL.personel(c->KatalogSQL.benzer(c,satir.urun())),l->{
                oneriler.getItems().setAll(l);durum.setText(l.isEmpty()?"Uygun öneri bulunamadı.":l.size()+" öneri.");
            });
        });
        var duzenle=dugme("Müşteriyi düzenle",()->{
            var kisi=kisiler.getValue();if(kisi==null){durum.setText("Önce müşteri seç.");return;}
            var pencere=new Dialog<Void>();
            pencere.initOwner(v.getScene().getWindow());pencere.setTitle("Müşteri düzenle");
            pencere.getDialogPane().getButtonTypes().setAll(new ButtonType("Vazgeç",ButtonBar.ButtonData.CANCEL_CLOSE));
            pencere.getDialogPane().setContent(musteriFormu(kisi,yeni->{
                pencere.close();sonMesaj[0]="Müşteri güncellendi.";
                kisiler.setValue(null);kisiler.getItems().set(kisiler.getItems().indexOf(kisi),yeni);kisiler.setValue(yeni);
            }));
            pencere.getDialogPane().setPrefSize(480,520);
            pencere.showAndWait();
        });
        var sil=dugme("Müşteriyi sil",()->{
            var kisi=kisiler.getValue();if(kisi==null){durum.setText("Önce müşteri seç.");return;}
            if(!silOnayi(kisi.toString()))return;
            calistir(v,durum,()->KatalogSQL.personel(c->{KatalogSQL.musteriSil(c,kisi.id());return true;}),ok->{
                kisiler.setValue(null);kisiler.getItems().remove(kisi);durum.setText("Müşteri silindi.");
            });
        });
        v.getChildren().addAll(secici, new HBox(8,duzenle,sil), new Label("Alışveriş geçmişi"), gecmis, aile, oner, oneriler, durum);
        return kaydir(v);
    }

    private static Node satisEkrani(UrunSecici sec) {
        var v=kutu("Satış yap"); var durum=bilgi();
        var secici=new MusteriSecici(v,durum); var kisiler=secici.kisiler;
        var sepet=new ListView<KatalogSQL.Kalem>();sepet.setPrefHeight(95);
        sec.bagla(v,durum);
        var adet=alan("Adet");adet.setText("1");var fiyat=alan("Birim fiyat (TL)");
        sec.urun.valueProperty().addListener((o, eski, yeni) -> {
            fiyat.clear();
            adet.setText("1");
        });

        var ekle=dugme("Sepete ekle",()->{
            if(kisiler.getValue()==null||sec.urun.getValue()==null){durum.setText("Müşteri ve parfüm seç.");return;}
            try{
                int n=Integer.parseInt(metin(adet));BigDecimal f=new BigDecimal(metin(fiyat).replace(',','.'));
                if(n<1||f.signum()<0||f.scale()>2||f.precision()-f.scale()>8)throw new NumberFormatException();
                sepet.getItems().add(new KatalogSQL.Kalem(sec.urun.getValue(),n,f));durum.setText("");
            }catch(NumberFormatException e){durum.setText("Pozitif tam adet ve en fazla iki ondalıklı birim fiyat gir.");}
        });
        var cikar=dugme("Seçili kalemi çıkar",()->{int i=sepet.getSelectionModel().getSelectedIndex();if(i>=0)sepet.getItems().remove(i);});
        var kaydet=dugme("Satışı kaydet",()->{
            var kisi=kisiler.getValue();var kalemler=List.copyOf(sepet.getItems());
            if(kisi==null||kalemler.isEmpty()){durum.setText("Müşteri seç ve sepete ürün ekle.");return;}
            calistir(v,durum,()->KatalogSQL.personel(c->KatalogSQL.satis(c,kisi.id(),kalemler)),id->{
                sepet.getItems().clear(); durum.setText("Satış kaydedildi. Satış no " + id);
            });
        });
        secici.disableProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(sepet.getItems()));
        v.getChildren().addAll(new Label("Müşteri"), secici, new Label("Parfüm"), sec,
                new HBox(8, new VBox(4,new Label("Adet"),adet),new VBox(4,new Label("Birim fiyat (TL)"),fiyat)),
                ekle, new Label("Sepet"), sepet, new HBox(8,cikar,kaydet), durum);
        return kaydir(v);
    }
}
