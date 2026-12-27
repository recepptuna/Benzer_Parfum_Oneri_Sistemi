import javafx.concurrent.Task;
import javafx.beans.property.ReadOnlyObjectWrapper;
import java.util.function.Function;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;

final class KatalogEkrani extends BorderPane {
    private final TextField arama = new TextField();
    private final ComboBox<String> cinsiyet = secenek("Kadın", "Erkek", "Unisex");
    private final ComboBox<String> mevsim = secenek("İlkbahar", "Yaz", "Sonbahar", "Kış");
    private final ComboBox<String> zaman = secenek("Gündüz", "Akşam/Gece");
    private final TableView<KatalogDeposu.Urun> liste = new TableView<>();
    private final VBox detay = new VBox(9);
    private final TextField notaArama = new TextField();
    private final ListView<String> notaListesi = new ListView<>();
    private final Map<String, Set<String>> secilenNotalar = new LinkedHashMap<>();
    private final Label secimOzeti = new Label();
    private final ComboBox<String> katman = secenek("Üst", "Orta", "Alt");
    private List<String> katmanNotalari = List.of();
    private final Label durum = new Label();
    private final Button yenile = new Button("Yenile");
    private List<KatalogDeposu.Urun> katalog = List.of();

    private final java.util.function.Consumer<KatalogDeposu.Urun> satisAc;
    private final Button temizle = new Button("Tümünü Göster");
    private final VBox aileler = new VBox(4);

    KatalogEkrani(java.util.function.Consumer<KatalogDeposu.Urun> satisAc) {
        this.satisAc = satisAc;
        setPadding(new Insets(20));
        arama.setId("katalogArama");
        arama.setPromptText("Parfüm, marka veya nota ara…");
        Button ara = new Button("Ara");
        temizle.getStyleClass().add("secondary-button");
        yenile.getStyleClass().add("secondary-button");
        durum.getStyleClass().add("catalog-status");
        HBox.setHgrow(arama, Priority.ALWAYS);
        VBox ust = new VBox(12, etiket("Parfüm Kataloğu", "app-title"), new HBox(10, arama, ara, temizle, yenile), durum);
        ust.setPadding(new Insets(0,0,14,0));
        ust.getStyleClass().add("catalog-header");
        BorderPane.setMargin(ust, new Insets(0, 0, 14, 0));
        setTop(ust);
        notaArama.setPromptText("Örn. bergamot");
        notaArama.setId("notaArama");
        katman.setId("notaKatmani");
        notaListesiniHazirla();
        Button secimiSil = new Button("Notaları temizle");
        secimiSil.setOnAction(e -> notalariTemizle());
        secimOzeti.setWrapText(true);
        VBox filtreler = new VBox(13, etiket("Filtreler", "section-title"), new Label("Cinsiyet"), cinsiyet,
                new Label("Mevsim"), mevsim, new Label("Kullanım zamanı"), zaman,
                new Separator(), etiket("Nota ara", "section-title"),
                new Label("Nota katmanı"), katman, notaArama, notaListesi, secimOzeti, secimiSil);
        filtreler.getStyleClass().add("filter-panel");
        filtreler.setPrefWidth(185);
        ScrollPane filtreKaydir = new ScrollPane(filtreler);
        filtreKaydir.setFitToWidth(true);
        filtreKaydir.setPrefWidth(196);
        filtreKaydir.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        setLeft(filtreKaydir);
        liste.setId("parfumListesi");
        liste.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        liste.setFixedCellSize(38);
        sutun("Parfüm", 190, KatalogDeposu.Urun::ad);
        sutun("Marka", 126, KatalogDeposu.Urun::marka);
        sutun("Koku ailesi", 90, KatalogDeposu.Urun::anaAile);
        stokSutunu();
        liste.setPlaceholder(new Label("Gösterilecek parfüm yok."));
        liste.getSelectionModel().selectedItemProperty().addListener((o, onceki, secili) -> detayGoster(secili));
        var dagilim = new TitledPane("Koku aileleri · İlk 6", aileler);
        dagilim.setAnimated(false);
        dagilim.setExpanded(false);
        VBox orta = new VBox(8, dagilim, liste);
        VBox.setVgrow(liste, Priority.ALWAYS);
        setCenter(orta);
        BorderPane.setMargin(orta, new Insets(0,14,0,14));
        detay.getStyleClass().add("detail-panel");
        ScrollPane kaydir = new ScrollPane(detay);
        kaydir.setFitToWidth(true);
        kaydir.setPrefWidth(302);
        kaydir.getStyleClass().add("showcase");
        kaydir.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        setRight(kaydir);
        ara.setOnAction(e -> filtrele());
        javafx.animation.PauseTransition bekle = new javafx.animation.PauseTransition(
                javafx.util.Duration.millis(250));
        bekle.setOnFinished(e -> filtrele());
        arama.textProperty().addListener((o, onceki, yeni) -> bekle.playFromStart());
        arama.setOnAction(e -> {
            bekle.stop();
            filtrele();
        });
        for (ComboBox<String> secim : List.of(cinsiyet, mevsim, zaman)) secim.setOnAction(e -> filtrele());
        notaArama.textProperty().addListener((o, onceki, yeni) -> notaSecenekleriniGoster());
        katman.setOnAction(e -> katmanNotalariniYenile());
        temizle.setOnAction(e -> {
            arama.clear();
            bekle.stop();
            notaArama.clear();
            notalariTemizle();
            katman.setValue("Tümü");
            for (ComboBox<String> secim : List.of(cinsiyet, mevsim, zaman)) secim.setValue("Tümü");
            filtrele();
        });
        yenile.setOnAction(e -> yukle());
        yukle();
    }

    /** Aramada yalnızca nota adlarını ve her notanın seçim kutusunu gösterir. */
    private void notaListesiniHazirla() {
        notaListesi.setId("notaListesi");
        notaListesi.setPrefHeight(180);
        notaListesi.setPlaceholder(new Label("Nota bulunamadı."));
        notaListesi.setCellFactory(view -> new ListCell<>() {
            private final CheckBox kutu = new CheckBox();
            {
                kutu.setOnAction(e -> {
                    String nota = getItem();
                    if (nota == null) return;
                    String kat = katman.getValue();
                    Set<String> secim = secilenNotalar.computeIfAbsent(kat, k -> new LinkedHashSet<>());
                    if (kutu.isSelected()) secim.add(nota);
                    else secim.remove(nota);
                    if (secim.isEmpty()) secilenNotalar.remove(kat);
                    secimiGoster();
                    filtrele();
                });
            }
            @Override protected void updateItem(String nota, boolean bos) {
                super.updateItem(nota, bos);
                setGraphic(bos || nota == null ? null : kutu);
                if (!bos && nota != null) {
                    kutu.setText(nota);
                    kutu.setSelected(secilenNotalar.getOrDefault(katman.getValue(), Set.of()).contains(nota));
                }
            }
        });
    }

    private <T> void sutun(String ad, double genislik, Function<KatalogDeposu.Urun, T> deger) {
        TableColumn<KatalogDeposu.Urun, T> sutun = new TableColumn<>(ad);
        sutun.setPrefWidth(genislik);
        sutun.setCellValueFactory(satir -> new ReadOnlyObjectWrapper<>(deger.apply(satir.getValue())));
        liste.getColumns().add(sutun);
    }

    /** Stok sütunu: 3 ve altındaki stok kırmızı yazılır. */
    private void stokSutunu() {
        TableColumn<KatalogDeposu.Urun, Integer> sutun = new TableColumn<>("Stok");
        sutun.setPrefWidth(55);
        sutun.setCellValueFactory(satir -> new ReadOnlyObjectWrapper<>(satir.getValue().stok()));
        sutun.setCellFactory(s -> new TableCell<>() {
            @Override protected void updateItem(Integer stok, boolean bos) {
                super.updateItem(stok, bos);
                setText(bos || stok == null ? null : stok.toString());
                getStyleClass().remove("az-stok");
                if (!bos && stok != null && stok <= 3) getStyleClass().add("az-stok");
            }
        });
        liste.getColumns().add(sutun);
    }

    private void secimiGoster() {
        List<String> ozet = new ArrayList<>();
        secilenNotalar.forEach((kat, adlar) -> ozet.add(kat + " · " + String.join(", ", adlar)));
        secimOzeti.setText(String.join("\n", ozet));
        secimOzeti.setManaged(!ozet.isEmpty());
        secimOzeti.setVisible(!ozet.isEmpty());
    }

    private void notalariTemizle() {
        secilenNotalar.clear();
        secimiGoster();
        notaListesi.refresh();
        filtrele();
    }

    /** Katalog sekmesine dönülünce güncel stok ve kayıtları getirir. */
    void sekmeAcildi() { if (!yenile.isDisabled()) yukle(); }

    /** JDBC sorgusunu pencereyi dondurmadan çalıştırır. */
    private void yukle() {
        yenile.setDisable(true);
        durum.setText("Katalog yükleniyor…");
        Task<List<KatalogDeposu.Urun>> is = new Task<>() {
            @Override protected List<KatalogDeposu.Urun> call() throws Exception { return KatalogDeposu.oku(); }
        };
        is.setOnSucceeded(e -> {
            var onceki = liste.getSelectionModel().getSelectedItem();
            katalog = is.getValue();
            yenile.setDisable(false);
            katmanNotalariniYenile();
            // Yenilemeden önce seçili olan parfüm hâlâ listedeyse yeniden seçilir.
            if (onceki != null) liste.getItems().stream().filter(p -> p.id() == onceki.id()).findFirst().ifPresent(p -> {
                liste.getSelectionModel().select(p);
                liste.scrollTo(p);
            });
        });
        is.setOnFailed(e -> {
            katalog = List.of();
            katmanNotalariniYenile();
            yenile.setDisable(false);
            durum.setText("Katalog okunamadı. PostgreSQL bağlantısını ve kullanıcı yetkisini kontrol edip Yenile’ye basın.");
            System.err.println("Katalog: " + is.getException().getMessage());
        });
        Thread.ofPlatform().daemon(true).start(is);
    }

    private static ComboBox<String> secenek(String... adlar) {
        ComboBox<String> kutu = new ComboBox<>();
        kutu.getItems().add("Tümü");
        kutu.getItems().addAll(adlar);
        kutu.setValue("Tümü");
        kutu.setMaxWidth(Double.MAX_VALUE);
        return kutu;
    }

    private static boolean uygun(String secim, String deger) {
        return "Tümü".equals(secim) || (deger != null && Arrays.asList(deger.split(", ")).contains(secim));
    }

    private static String araMetni(String s) {
        return s.replace('İ','i').replace('ı','i').toLowerCase(Locale.ROOT);
    }

    /** Seçili katmanda kullanılan gerçek nota adlarını bir kez toplayıp sıralar. */
    private void katmanNotalariniYenile() {
        Set<String> adlar = new HashSet<>();
        String secim = katman.getValue();
        for (var p : katalog) {
            if ("Tümü".equals(secim) || "Üst".equals(secim)) adlar.addAll(p.ust());
            if ("Tümü".equals(secim) || "Orta".equals(secim)) adlar.addAll(p.orta());
            if ("Tümü".equals(secim) || "Alt".equals(secim)) adlar.addAll(p.alt());
        }
        katmanNotalari = adlar.stream().sorted(java.text.Collator.getInstance(
                Locale.forLanguageTag("tr"))).toList();
        notaSecenekleriniGoster();
        secimiGoster();
        filtrele();
    }

    /** Yazılan metin yalnızca işaretlenebilecek nota listesini daraltır. */
    private void notaSecenekleriniGoster() {
        String aranan = araMetni(notaArama.getText().strip());
        notaListesi.getItems().setAll(katmanNotalari.stream()
                .filter(ad -> araMetni(ad).contains(aranan)).toList());
        notaListesi.refresh();
    }

    private boolean notaUygun(KatalogDeposu.Urun p) {
        for (var secim : secilenNotalar.entrySet()) {
            Set<String> notalar = secim.getValue();
            boolean uygun = switch (secim.getKey()) {
                case "Üst" -> p.ust().containsAll(notalar);
                case "Orta" -> p.orta().containsAll(notalar);
                case "Alt" -> p.alt().containsAll(notalar);
                default -> notalar.stream().allMatch(n -> p.ust().contains(n)
                        || p.orta().contains(n) || p.alt().contains(n));
            };
            if (!uygun) return false;
        }
        return true;
    }

    /** Ürün listesini genel arama ve seçili filtrelere göre günceller. */
    private void filtrele() {
        String anahtar = araMetni(arama.getText().strip());
        var sonuc = katalog.stream().filter(p -> uygun(cinsiyet.getValue(), p.cinsiyet())
                && uygun(mevsim.getValue(), p.mevsim()) && uygun(zaman.getValue(), p.zaman())
                && notaUygun(p)
                && (anahtar.isEmpty() || araMetni(String.join(" ", p.marka(), p.ad(),
                        String.join(", ", p.ust()), String.join(", ", p.orta()), String.join(", ", p.alt())))
                        .contains(anahtar))).toList();
        aileDagilimi(sonuc);
        liste.getItems().setAll(sonuc);
        if (!liste.getSortOrder().isEmpty()) liste.sort();
        if (sonuc.isEmpty()) detayGoster(null);
        else liste.getSelectionModel().selectFirst();
        durum.setText(sonuc.size() + " parfüm");
    }

    private void aileDagilimi(List<KatalogDeposu.Urun> urunler) {
        Map<String, Integer> adetler = new TreeMap<>();
        for (var urun : urunler) {
            String aile = urun.anaAile();
            if (aile != null && !aile.isBlank()) adetler.merge(aile, 1, Integer::sum);
        }
        aileler.getChildren().clear();
        if (adetler.isEmpty()) {
            aileler.getChildren().add(new Label("Eşleşen koku ailesi yok."));
            return;
        }
        int enCok = Collections.max(adetler.values(), Comparator.naturalOrder());
        adetler.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey())).limit(6).forEach(aile -> {
            Label ad = new Label(aile.getKey());
            ad.setMinWidth(100);
            var cubuk = new ProgressBar((double) aile.getValue() / enCok);
            cubuk.setMaxWidth(Double.MAX_VALUE);
            cubuk.getStyleClass().add("family-bar");
            HBox.setHgrow(cubuk, Priority.ALWAYS);
            Label sayi = new Label(aile.getValue().toString());
            sayi.setMinWidth(38);
            var satir = new HBox(8, ad, cubuk, sayi);
            satir.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            aileler.getChildren().add(satir);
        });
    }

    private void oneriAc(int id, Label bilgi) {
        var urun = katalog.stream().filter(p -> p.id() == id).findFirst();
        if (urun.isEmpty()) {
            bilgi.setText("Bu ürün katalogda yok. Kataloğu yenile.");
            return;
        }
        if (!liste.getItems().contains(urun.get())) temizle.fire();
        liste.getSelectionModel().select(urun.get());
        liste.scrollTo(urun.get());
    }

    private static Label etiket(String metin, String stil) {
        Label etiket = new Label(metin);
        etiket.setWrapText(true);
        etiket.getStyleClass().add(stil);
        return etiket;
    }

    /** Seçilen parfümün sınıflandırmasını ve katman sırasındaki notalarını gösterir. */
    private void detayGoster(KatalogDeposu.Urun p) {
        detay.getChildren().clear();
        if (p == null) return;
        Region kapak = new Region();
        kapak.getStyleClass().add("bottle-cap");
        Label govde = etiket(p.marka().isBlank() ? "" : p.marka().substring(0, 1), "bottle-glass");
        govde.setAlignment(javafx.geometry.Pos.CENTER);
        VBox sise = new VBox(kapak, govde);
        sise.setAlignment(javafx.geometry.Pos.CENTER);
        sise.getStyleClass().add("bottle-stage");
        detay.getChildren().addAll(sise, etiket(p.marka(), "brand-name"), etiket(p.ad(), "perfume-name"));
        Label stok = etiket("Stok · " + p.stok() + (p.stok() == 0 ? " (tükendi)" : p.stok() <= 3 ? " (az kaldı)" : " adet"), "stock");
        if (p.stok() <= 3) stok.getStyleClass().add("stock-low");
        detay.getChildren().addAll(stok, new Separator(), etiket("Koku notaları", "detail-heading"));
        alan("Üst", String.join(", ", p.ust()));
        alan("Orta", String.join(", ", p.orta()));
        alan("Alt", String.join(", ", p.alt()));
        detay.getChildren().add(new Separator());
        Button benzer = new Button("En benzer 5 parfümü göster");
        VBox oneriler = new VBox(6);
        Label bilgi = new Label();
        bilgi.setWrapText(true);
        VBox bolum = new VBox(6, benzer, bilgi, oneriler);
        benzer.setOnAction(e -> MagazaSekmeleri.calistir(bolum, bilgi,
                () -> KatalogSQL.personel(c -> KatalogSQL.benzer(c, p.id())), sonuc -> {
                    oneriler.getChildren().clear();
                    for (var oneri : sonuc) {
                        Button ac = new Button(oneri.ad());
                        ac.setWrapText(true);
                        ac.setMaxWidth(Double.MAX_VALUE);
                        ac.getStyleClass().add("recommendation");
                        ac.setOnAction(event -> oneriAc(oneri.id(), bilgi));
                        oneriler.getChildren().add(ac);
                    }
                    bilgi.setText(sonuc.isEmpty() ? "Uygun benzer parfüm bulunamadı." : sonuc.size() + " öneri");
                }));
        Button sat = new Button(p.stok() > 0 ? "Satış yap" : "Stok tükendi");
        sat.setMaxWidth(Double.MAX_VALUE);
        sat.setDisable(p.stok() <= 0);
        sat.setOnAction(e -> satisAc.accept(p));
        detay.getChildren().addAll(bolum, sat);
        alan("Cinsiyet", p.cinsiyet()); alan("Mevsim", p.mevsim()); alan("Kullanım zamanı", p.zaman());
        alan("Ana aile", p.anaAile()); alan("İkincil aile", p.ikincilAile()); alan("Karakter", p.karakter());

    }

    private void alan(String baslik, String deger) {
        Label ad = etiket(baslik, "detail-key");
        ad.setMinWidth(92);
        Label metin = etiket(deger == null || deger.isBlank() ? "—" : deger, "detail-value");
        metin.setMinWidth(0);
        HBox satir = new HBox(8, ad, metin);
        HBox.setHgrow(metin, Priority.ALWAYS);
        detay.getChildren().add(satir);
    }
}