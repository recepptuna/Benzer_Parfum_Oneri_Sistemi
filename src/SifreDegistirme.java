import javafx.event.ActionEvent;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** Hesaba ait eski parolayı doğrulayarak yeni parolayı PostgreSQL'de kaydeder. */
final class SifreDegistirme {
    private SifreDegistirme() {}

    static void ac(Window sahip, String hesap, Label girisMesaji) {
        Dialog<Void> pencere = new Dialog<>();
        pencere.initOwner(sahip);
        pencere.setTitle("Şifre değiştir");
        pencere.setHeaderText("Hesap · " + hesap);
        var mevcut = new PasswordField();
        var yeni = new PasswordField();
        var tekrar = new PasswordField();
        var durum = MagazaSekmeleri.bilgi();
        var form = new VBox(7, new Label("Mevcut şifre"), mevcut, new Label("Yeni şifre"), yeni,
                new Label("Yeni şifre (tekrar)"), tekrar, durum);
        pencere.getDialogPane().setContent(form);
        var kaydet = new ButtonType("Kaydet", ButtonBar.ButtonData.OK_DONE);
        var vazgec = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
        var panel = pencere.getDialogPane();
        panel.getButtonTypes().setAll(kaydet, vazgec);
        var tus = (Button) panel.lookupButton(kaydet);
        tus.disableProperty().bind(form.disableProperty());
        panel.lookupButton(vazgec).disableProperty().bind(form.disableProperty());
        pencere.setOnCloseRequest(e -> { if (form.isDisabled()) e.consume(); });
        tus.addEventFilter(ActionEvent.ACTION, e -> {
            e.consume();
            String onceki = mevcut.getText();
            String sonraki = yeni.getText();
            if (onceki.isEmpty() || sonraki.isEmpty()) {
                durum.setText("Mevcut ve yeni şifreyi gir.");
                return;
            }
            if (!sonraki.equals(tekrar.getText())) {
                durum.setText("Yeni şifreler birbiriyle eşleşmiyor.");
                return;
            }
            char[] parola = sonraki.toCharArray();
            mevcut.clear();
            yeni.clear();
            tekrar.clear();
            MagazaSekmeleri.calistir(form, durum, () -> {
                KatalogSQL.sifreDegistir(hesap, onceki, parola);
                return true;
            }, tamam -> {
                girisMesaji.setText("Şifren değiştirildi. Yeni şifrenle giriş yap.");
                pencere.close();
            });
        });
        pencere.showAndWait();
    }
}
