# Parfüm Kataloğu ve Nota Benzerliği Öneri Sistemi

BMT-311 Veri Tabanı Yönetim Sistemleri dönem projesi. Gazi Üniversitesi, 2026-2027 Güz.

Hazırlayanlar: Recep Tuna Göldal, Eren Karaduman

Parfüm satan bir mağaza için masaüstü uygulaması. 8.084 parfüm içinde arama yapar, seçilen parfüme en çok benzeyen beş parfümü bulur, müşteri, satış ve stok işlemlerini yürütür.

![Katalog ekranı](docs/katalog.png)

## Özellikler
- Parfüm, marka ve müşteri için ekleme, listeleme, güncelleme, silme ve arama
- Nota, koku ailesi ve cinsiyete göre benzerlik puanı
- İki kullanıcı tipi: çalışan ve yetkili
- Trigger: satışta stoğu düşürür, stok yetmezse satışı reddeder
- Stored procedure: `satis_tamamla` ve `stok_girisi`
- 3NF'ye göre tasarlanmış 15 tablo

## Kullanılan teknolojiler
Java 25, JavaFX 25, Maven, PostgreSQL 16

## Kurulum
1. JDK 25 ve PostgreSQL 16 (veya üstü) kurulu olmalı.
2. Proje klasöründe veritabanını kur. Komut iki uygulama hesabı için yeni şifre belirlemeni ister:

   ```
   psql -q -U postgres -d postgres -f kurulum.sql
   ```
3. Projeyi IntelliJ IDEA ile aç ve `Main` sınıfını çalıştır.
4. Belirlediğin çalışan şifresiyle giriş yap. Yetkili panelinde yetkili şifresini kullan.

## Dosyalar
| Dosya | İçerik |
|---|---|
| `kurulum.sql` | Veritabanının tamamı: tablolar, veriler, trigger, procedure ve yetkiler |
| `stok_trigger_procedure.sql` | Trigger ve procedure kodları, okumak için ayrı dosya. Kurulumda ayrıca çalıştırmak gerekmez |
| `src/` | Java kaynak kodu |
| `docs/` | ER diyagramı ve veritabanı diyagramı |

## Diyagramlar
- [ER diyagramı](docs/er_diyagrami.png)
- [Veritabanı diyagramı](docs/veritabani_diyagrami.png)

Parfüm verileri Fragrantica'dan toplanmış, temizlenip düzenlenmiştir. Müşteri kayıtları uydurmadır.
