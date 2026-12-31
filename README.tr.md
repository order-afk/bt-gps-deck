[English](README.md) | **Türkçe**

<p>
  <img src="docs/pictures/icon-deck.svg" width="72" height="72" alt="BT GPS Tablet simgesi">
</p>

# bt-gps-deck

GPS'i olmayan, yalnızca Wi-Fi'li bir Android tableti, telefonun konumunu Bluetooth üzerinden [Organic Maps](https://organicmaps.app)'e aktararak internetsiz çalışan bir araç navigasyon ekranına çevirir.

**[Son sürümü indir (APK + SHA256SUMS)](https://github.com/order-afk/bt-gps-deck/releases/latest)**

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/pictures/home-night-tr.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/pictures/home-day-tr.png">
  <img alt="BT GPS Tablet Horizon ana ekranı: canlı durum, hız, saat, harita düğmesi, kayıtlı yerler, müzik kontrolleri ve Tümü düğmesi" src="docs/pictures/home-day-tr.png" width="840">
</picture>

[![Son sürüm](https://img.shields.io/github/v/release/order-afk/bt-gps-deck)](https://github.com/order-afk/bt-gps-deck/releases/latest)
[![Lisans: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![CI](https://github.com/order-afk/bt-gps-deck/actions/workflows/ci.yml/badge.svg)](https://github.com/order-afk/bt-gps-deck/actions/workflows/ci.yml)
[![Android](https://img.shields.io/badge/Android-10%2B%20tablet%20%7C%2012%2B%20telefon-3DDC84)](https://github.com/order-afk/bt-gps-deck/releases/latest)

## Neden

Uygun fiyatlı birçok Android tabletin ekranı iyidir ama GPS çipi yoktur; bu yüzden üzerlerindeki harita uygulamaları aracı takip edemez. Cebinizdeki telefonda ise GPS alıcısı vardır. **bt-gps-deck** iki cihazı doğrudan Bluetooth ile bağlar — **GPS ve navigasyon için internet gerekmez** — ve arabada tek bakışta okunabilen, büyük düğmeli yatay bir ana ekran sunar.

| Uygulama | Görevi ve gereksinimleri |
| --- | --- |
| <img src="docs/pictures/icon-phone.svg" width="32" height="32" alt=""> **BT GPS Telefon** (`bt-gps-phone`) | Telefonun GPS konumunu Bluetooth ile gönderir. Android 12+ (minSdk 31). `INTERNET` izni yok. |
| <img src="docs/pictures/icon-deck.svg" width="32" height="32" alt=""> **BT GPS Tablet** (`bt-gps-deck`) | Tablette konumu alır, Organic Maps'e aktarır ve Horizon ana ekranını sunar. Android 10+ (minSdk 29), yatay ekran. `INTERNET` izni yok. |
| <img src="docs/pictures/icon-radio.svg" width="32" height="32" alt=""> **BT GPS Radyo** (`bt-gps-radio`, isteğe bağlı) | İnternet radyosunu tablete aktarır. Android 10+ (minSdk 29), internet gerektirir. Konum ve Bluetooth izni yok. |

Üç uygulama da dili Türkçe olan cihazlarda Türkçe, diğer dillerde İngilizce çalışır.

## Nasıl görünür

> Aşağıdaki tüm uygulama ekran görüntüleri ve harita tekrarı, [`deck/src/debug/assets/drive.csv`](deck/src/debug/assets/drive.csv) dosyasındaki **sentetik örnek verilerden** (uydurma bir İstanbul rotası) üretilmiştir. Yer adları, şarkılar, sanatçılar, radyo istasyonları ve kapak görselleri uydurmadır. Gerçek tablet fotoğrafı veya kişisel konum kullanılmamıştır. [Nasıl üretildikleri](docs/pictures/README.md).

| Ekran | Önizleme (açık/koyu temaya uyar) |
| --- | --- |
| **Müzik** — kapak rengine uyan tema, büyük oynatma düğmeleri, ses ve parlaklık çubukları | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/music-night-tr.png"><source media="(prefers-color-scheme: light)" srcset="docs/pictures/music-day-tr.png"><img alt="Uydurma kapak, büyük düğmeler, ses ve parlaklık çubukları içeren BT GPS Tablet müzik ekranı" src="docs/pictures/music-day-tr.png" width="420"></picture> |
| **Radyo** (isteğe bağlı) — altı büyük istasyon kutusu ve oynatma kontrolleri | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/radio-night-tr.png"><source media="(prefers-color-scheme: light)" srcset="docs/pictures/radio-day-tr.png"><img alt="Altı büyük istasyon kutusu gösteren BT GPS Tablet radyo ekranı" src="docs/pictures/radio-day-tr.png" width="420"></picture> |
| **Tümü** — kayıtlı yerler, müzik, radyo, uygulamalar, kurulum kontrol listesi ve ayarlar | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/everything-night-tr.png"><source media="(prefers-color-scheme: light)" srcset="docs/pictures/everything-day-tr.png"><img alt="Kayıtlı yerler, müzik, radyo, uygulamalar, kurulum ve tablet ayarları kutularını gösteren BT GPS Tablet Tümü ekranı" src="docs/pictures/everything-day-tr.png" width="420"></picture> |
| **BT GPS Telefon** — tek seferlik kurulum ve hazır durumu *(tek koyu ekran kullanır)* | <img alt="Genel arka plan açık tutma yönergelerini gösteren BT GPS Telefon hazır ekranı" src="docs/pictures/phone-tr.png" width="220"> |

![Organic Maps, sentetik drive.csv rotasını takip ederken sağ altta uygulamanın Ana Ekran ve Çal/Duraklat düğmeleri](docs/pictures/map.png)

*Harita: Organic Maps, harita verisi © [OpenStreetMap](https://www.openstreetmap.org/copyright) katkıda bulunanları. Sağ alttaki iki düğme BT GPS Tablet'e aittir.*

## Özellikler

- **Otomatik Bluetooth uyandırma:** BT GPS Tablet açıldığında telefon Bluetooth RFCOMM ve Companion Device Presence ile kendiliğinden göndermeye başlar. *Kısıt:* Agresif üretici pil yöneticileri (HyperOS, EMUI, Samsung, Lenovo), sistem ayarlarından otomatik başlatma ve kısıtlamasız pil bir kez açılmazsa arka plan uygulamasını kapatabilir.
- **Yalnızca taze GPS, uydurma veri yok:** Yeni konum gelmezse 3 saniye sonra uyarır; 8 saniyeden eski konumları asla göstermez veya yayınlamaz; hız ya da yön uydurmaz. *Kısıt:* Tünellerde veya telefonun GPS sinyali kesildiğinde, yeni konum gelene kadar harita sabit kalır.
- **Organic Maps ile internetsiz navigasyon:** Kayıtlı yer kutuları tek dokunuşla Organic Maps'i o koordinatta açar ve yatay ekranda haritanın üstünde iki isteğe bağlı düğme durur (Ana ekran / Çal-Duraklat). *Kısıtlar:* Rota başlatmak Organic Maps içinde **iki dokunuş** ister ("Varış yeri", sonra "Başla"); internetsiz Türkçe sesli yönlendirme F-Droid'deki **eSpeak NG** motorunu kullanır; tablet dikey tutulduğunda harita üstü düğmeler gizlenir.
- **Horizon gündüz/alacakaranlık/gece ekranı ve medya:** Renkleri güneş yüksekliğine göre ayarlar; tüm dokunma alanları en az 56 dp'dir; müzik kontrolleri ve parlaklık çubuğu içerir. *Kısıtlar:* Şarkı adı, sanatçı ve kapak için isteğe bağlı Bildirim Erişimi izni gerekir (bildirimlerin kendisi okunmaz); parlaklık çubuğu için isteğe bağlı "Sistem ayarlarını değiştirme" (`WRITE_SETTINGS`) izni gerekir.
- **İsteğe bağlı internet radyosu (`bt-gps-radio`):** Büyük istasyon kutuları, [Radio Browser](https://www.radio-browser.info) araması, bağlantı kopunca veya ses odağı gidince otomatik duraklatma. *Kısıtlar:* Telefon üzerinden internete bağlıyken mobil veri harcar (64 kbit/s'de saatte ~29 MB, 128 kbit/s'de ~58 MB; her istasyonda gösterilir); birçok istasyon şifresiz yayın yaptığı için yalnızca bu uygulamada düz `http://` akışlarına izin verilir (arama her zaman HTTPS kullanır); Radio Browser istasyon tıklamalarını sayar. Gerçek FM radyo için tablet üreticisinin kendi FM uygulaması gerekir.
- **Otomatik kapanma ve sıcaklık uyarısı:** Araç elektriği kesildikten 30 saniye sonra bağlantıyı kapatır ("Açık kalsın" seçeneği vardır) ve pil sıcaklığı 45 °C'ye ulaştığında uyarır. *Kısıt:* Uyarı yalnızca uygulama etkinken çalışır; tableti asla sıcak ve park halindeki araçta bırakmayın.
- **Sıkı gizlilik ve izin sınırları:** `:phone` ve `:deck` uygulamalarında **`INTERNET` izni yoktur**. İsteğe bağlı `:radio` bilinçli olarak `INTERNET` izni içerir ancak **konum ve Bluetooth izni yoktur**. Üçünde de Google Play servisleri, Firebase, reklam, analiz veya hesap yoktur; bu kurallar CI'da her üretilen APK üzerinde otomatik doğrulanır.

| Test düzeyi | Doğrulananlar |
| --- | --- |
| **Gerçek donanım** (Huawei MatePad T8 / Android 10 ve Poco X7 Pro) | Cepten uyanma, Bluetooth GPS köprüsü, Organic Maps canlı takibi ve harita üstü düğmelerin yerleşimi. |
| **Android emülatörleri** (CI: API 29 GMS'siz ve API 35 GMS'li) | Organic Maps'in `drive.csv` rotasını baştan sona takip etmesi; radyo keşfi, yerel akış oynatma, ses odağı ve düğme kontrolleri. |
| **Açık kontrol listesi** ([`docs/DEVICE_CHECKLIST.md`](docs/DEVICE_CHECKLIST.md)) | Hareket halinde tam yol testi (tünel, sıcaklık, hoparlörden ses), gerçek radyo istasyonları/mobil veri ve diğer tablet/telefon modelleri. |

## Kurulum

1. **Sürümü indirin:** [GitHub Releases](https://github.com/order-afk/bt-gps-deck/releases/latest) sayfasından `bt-gps-phone-*.apk`, `bt-gps-deck-*.apk`, isteğe bağlı `bt-gps-radio-*.apk` ve `SHA256SUMS` dosyalarını indirin.
2. **Özet değerlerini doğrulayın** (önerilir):
   ```bash
   sha256sum -c SHA256SUMS
   ```
3. **APK'ları kurun:** `bt-gps-phone-*.apk` telefona, `bt-gps-deck-*.apk` tablete ve istiyorsanız `bt-gps-radio-*.apk` tablete kurulur.
   - Üç APK'yı da her zaman **aynı sürümden** alın. BT GPS Tablet, BT GPS Radyo'yu imzasından tanır; sürüm ve debug APK'ları karıştırılamaz.
   - **Debug sürümden mi geçiyorsunuz?** İmza anahtarları farklı olduğu için imzalı sürüm debug sürümünün üstüne kurulmaz. Önce kayıtlı yerlerinizi ve istasyonlarınızı not edin, debug uygulamalarını kaldırın, ardından sürüm APK'larını kurup kurulumu yeniden yapın.
   - Daha yeni sürümler, kaldırmaya gerek kalmadan eski sürümün üstüne kurulur.
4. Tablete **[Organic Maps](https://organicmaps.app)** kurun ve gereken çevrimdışı haritaları uygulama içinden indirin.
5. **Çevrimdışı ses (eSpeak NG) kurun:** Türkçe sesli yönlendirme için F-Droid'den **eSpeak NG** (`com.reecedunn.espeak`) kurun, Android ses ayarlarında varsayılan motor yapın; ardından Organic Maps'i yeniden başlatıp **Sesli Yönlendirme** ve Türkçe ses dilini açın.
6. **Eşleştirin ve kurulumu tamamlayın:** Telefon ve tableti Bluetooth ayarlarından eşleştirin. Tablette **Geliştirici seçenekleri**ni açın (*Yapı numarası*na yedi kez dokunarak) ve **Sahte konum uygulaması seç** seçeneğini **BT GPS Tablet** yapın. Her iki cihazda da Konum'u açın, iki uygulamayı da çalıştırıp uygulama içi kurulum adımlarını (markaya özel otomatik başlatma ve pil ayarları dahil) tamamlayın.
7. **Yola çıkmadan başlatın:** **BT GPS Tablet**'i Organic Maps'ten önce açın (Organic Maps konum sağlayıcısını açılışta kontrol eder). Tüm ayarları araç park halindeyken yapın.

## Sık sorulanlar

**GPS ve navigasyon internetsiz çalışır mı?**
Evet. Ne BT GPS Telefon'da ne de BT GPS Tablet'te `INTERNET` izni vardır; Organic Maps indirilen çevrimdışı haritalarla çalışır. Yalnızca isteğe bağlı BT GPS Radyo internet gerektirir.

**BT GPS Tablet neden Bildirim Erişimi ister?**
Yalnızca ana ekranda ve müzik ekranında şarkı adı, sanatçı ve kapak görmek isterseniz. Android aktif medya oturumu bilgilerini yalnızca bu izinle verir; uygulama bildirimlerinizi okumaz. Temel çal/duraklat/ileri düğmeleri bu izin olmadan da çalışır.

**Android 13+ sürümünde izin anahtarı kilitli görünüyor.**
Kilitli anahtara bir kez dokunup uyarıyı kapatın. Ardından *Uygulama bilgisi* → sağ üstteki üç nokta → **Kısıtlanmış ayarlara izin verme** seçeneğine dokunun (adı ters gibi dursa da kilidi bu açar) ve anahtarı yeniden deneyin.

**Organic Maps'te rota başlatmak neden iki dokunuş sürüyor?**
BT GPS Tablet kayıtlı yeri standart bir `geo:` bağlantısıyla açar; böylece Organic Maps canlı konumunuzdan rota hesaplar. Ardından Organic Maps içinde varış yerini onaylayıp ("Varış yeri") "Başla"ya dokunmanız gerekir.

**Yeni sürüm APK'sı mevcut debug APK'nın üstüne neden kurulmuyor?**
Debug ve sürüm paketleri farklı anahtarlarla imzalanır. Kayıtlı yerlerinizi ve istasyonlarınızı not edip her iki cihazdaki debug uygulamalarını kaldırın, aynı sürümden çıkan APK'ları kurun ve kurulumu baştan yapın.

## Geliştirme

| Modül | Görevi |
| --- | --- |
| `:phone` | `app.btgpsdeck.phone` — Bluetooth GPS gönderici (Android 12+, `INTERNET` yok) |
| `:deck` | `app.btgpsdeck.deck` — Tablet alıcısı, sahte GPS sağlayıcısı, Horizon arayüzü (Android 10+, `INTERNET` yok) |
| `:radio` | `app.btgpsdeck.radio` — İsteğe bağlı Media3 internet radyosu (`INTERNET`, konum/Bluetooth yok) |
| `:core` | Saf Kotlin protokol, paketleme, gün ışığı, sinyal, park ve sıcaklık kuralları |

- Tasarım belgeleri: [`docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`](docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md) ve [`docs/superpowers/specs/2026-12-30-horizon-design.md`](docs/superpowers/specs/2026-12-30-horizon-design.md)
- Yol haritası: [`docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md`](docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md)

### Derleme ve Kalite Kapısı (QA Gate)

JDK 17+ ve `ANDROID_HOME` içinde kurulu bir Android SDK gerektirir.

```bash
./scripts/qa-gate.sh
```

Bu komut birim testlerini, lint kontrollerini, debug/release derlemelerini çalıştırır; APK izinlerini ve Google Play servisleri / Firebase sınıflarının olmadığını doğrular; tek kullanımlık bir anahtarla sürüm imzalamayı dener ve `keystore/debug.keystore` anahtarının sürüm için reddedildiğini kontrol eder.

### Telefon Olmadan Sentetik Sürüş Oynatma

```bash
adb shell am start -n app.btgpsdeck.deck/.replay.ReplayActivity
```

Debug derlemeleri `deck/src/debug/assets/drive.csv` dosyasını (İstanbul'da kırmızı ışık ve tünel içeren 200 saniyelik sentetik rota) oynatır.

### README Ekran Görüntülerini Yeniden Üretme

```bash
BT_GPS_DECK_IMAGES="$PWD/docs/pictures" ./scripts/readme-pictures.sh
```

`ReadmePicturesTest` (`:deck`) ve `PhoneReadmePicturesTest` (`:phone`), `BT_GPS_DECK_IMAGES` tanımlı değilse varsayılan olarak atlanır; bu yüzden normal `./gradlew test` ve `./scripts/qa-gate.sh` çalıştırmaları görselleri değiştirmez. Betik SVG uygulama simgelerini de yeniler, `map.png` dosyasını 300 KB altına optimize eder ve dosya başı 300 KB / toplam 2 MB bütçelerini doğrular.

### Emülatör Testi ve Sürüm Yayımlama

CI, [`scripts/emulator-check.py`](scripts/emulator-check.py) betiğini API 29 (Google servisleri olmadan) ve API 35 (Google servisleri ile) emülatörlerinde güncel Organic Maps web APK'sı ile çalıştırır. İmzalı sürümler `main` üzerinde **Actions → Release → Run workflow** ile hazırlanır (bkz. [`.github/workflows/release.yml`](.github/workflows/release.yml)). İmza anahtarı yalnızca GitHub `release` ortamı gizli değişkenlerinde tutulur, depoda bulunmaz.

## Yardım ve katkı

- **Başka bir tablet veya telefonda denemek:** [`docs/DEVICE_CHECKLIST.md`](docs/DEVICE_CHECKLIST.md) listesini izleyip cihaz modeli, Android sürümü ve sonuçlarla bir [GitHub Issue](https://github.com/order-afk/bt-gps-deck/issues) açabilirsiniz.
- **Hata bildirimi:** Her iki uygulamadaki **Kayıtları paylaş** düğmesini kullanın (tablette **Tümü → Kurulum**). Kayıtlar zamanlama, kopma nedenleri ve uyanma tetikleyicilerini içerir; GPS koordinatı içermez.

## Yasal uyarı

Tüm ayarları yapın ve hedefinizi **yola çıkmadan önce** seçin. Direksiyondayken tableti kullanmayın; yanınızdaki yolcuya bırakın ya da hiç dokunmayın. Tableti görüş alanınızı, hava yastıklarını ve araç kontrollerini kapatmayacak şekilde sabitleyin ve yerel trafik kurallarına uyun. **Tableti asla sıcak ve park halindeki araçta bırakmayın**; aşırı sıcaklık pile zarar verip şişmeye veya yangına yol açabilir. Bu yazılım herhangi bir garanti olmaksızın olduğu gibi sunulur.

## Lisans

Copyright (C) 2026 order-afk

`GPL-3.0-or-later` (GNU Genel Kamu Lisansı v3.0 veya sonraki bir sürümü) ile lisanslanmıştır. Tam metin: [`LICENSE`](LICENSE).
