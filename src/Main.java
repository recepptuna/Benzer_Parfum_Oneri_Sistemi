import javafx.application.Application;
import javafx.scene.Scene;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;
import java.util.Objects;

public class Main {
    /** IntelliJ'den çalıştırıldığında JavaFX penceresini başlatır. */
    public static void main(String[] args) {
        Application.launch(MusteriEkrani.class, args);
    }

    public static class MusteriEkrani extends Application {
        /** Çalışan girişinden sonra mağaza ekranlarını açar. */
        @Override
        public void start(Stage pencere) {
            VBox form = MagazaSekmeleri.kutu("Çalışan girişi");
            form.setMaxSize(440, javafx.scene.layout.Region.USE_PREF_SIZE);
            form.setAlignment(Pos.CENTER_LEFT);
            PasswordField sifre = new PasswordField();
            sifre.setPromptText("Çalışan şifresi");
            Label durum = MagazaSekmeleri.bilgi();
            Button gir = MagazaSekmeleri.dugme("Giriş yap", () -> {
                String parola = sifre.getText();
                if (parola.isEmpty()) {
                    durum.setText("Çalışan şifresini gir.");
                    return;
                }
                sifre.clear();
                MagazaSekmeleri.calistir(form, durum, () -> {
                    KatalogSQL.personelGirisi(parola);
                    return true;
                }, tamam -> magazaAc(pencere));
            });
            gir.setDefaultButton(true);
            Button degistir = MagazaSekmeleri.dugme("Şifremi değiştir", () -> {
                sifre.clear();
                SifreDegistirme.ac(pencere, KatalogSQL.CALISAN_HESABI, durum);
            });
            form.getStyleClass().add("login-form");
            Label magasin = new Label("Parfüm Mağazası");
            magasin.getStyleClass().add("login-brand");
            magasin.setMaxWidth(Double.MAX_VALUE);
            gir.setMaxWidth(Double.MAX_VALUE);
            degistir.getStyleClass().add("secondary-button");
            degistir.setMaxWidth(Double.MAX_VALUE);
            durum.managedProperty().bind(durum.textProperty().isNotEmpty());
            durum.visibleProperty().bind(durum.managedProperty());
            form.getChildren().add(0, magasin);
            form.getChildren().addAll(new Label("Hesap · " + KatalogSQL.CALISAN_HESABI), sifre, gir, degistir, durum);
            StackPane giris = new StackPane(form);
            giris.getStyleClass().add("login-background");
            Scene sahne = new Scene(giris, 1120, 710);
            sahne.getStylesheets().add(Objects.requireNonNull(
                    Main.class.getResource("/style.css")).toExternalForm());
            pencere.setTitle("Parfüm Mağazası");
            pencere.setScene(sahne);
            pencere.show();
            sifre.requestFocus();
        }

        private void magazaAc(Stage pencere) {
            TabPane sekmeler = new TabPane();
            var satisAc = MagazaSekmeleri.ekle(sekmeler);
            KatalogEkrani katalog = new KatalogEkrani(satisAc);
            Tab katalogSekmesi = new Tab("Katalog", katalog);
            sekmeler.getTabs().addFirst(katalogSekmesi);
            sekmeler.getSelectionModel().select(katalogSekmesi);
            katalogSekmesi.setOnSelectionChanged(e -> { if (katalogSekmesi.isSelected()) katalog.sekmeAcildi(); });
            sekmeler.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

            pencere.getScene().setRoot(sekmeler);
        }

        @Override
        public void stop() {
            KatalogSQL.oturumuKapat();
        }
    }
}
