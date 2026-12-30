# bt-gps-deck

[English](README.md) · **Türkçe**

GPS'i olmayan bir Android tableti arabada navigasyon ekranına çevirir. Telefon konumunu Bluetooth ile gönderir, tablet de onu
internetsiz çalışan ücretsiz harita uygulaması [Organic Maps](https://organicmaps.app)'e verir.

![Gündüz ana ekran: hız, saat ve harita, iki yer ile müzik için büyük düğmeler](docs/pictures/home-day-tr.png)

Ucuz tabletlerin çoğunda güzel bir ekran var ama GPS çipi yok. Bu yüzden üzerlerindeki harita arabayı takip edemez. Cebindeki telefonda ise
GPS var. Bu uygulamalar ikisini birleştirir ve arabada kolayca basılacak büyüklükte düğmeleri olan bir ana ekran ekler.

## Ne yapar?

- **Harita arabayı takip eder.** Tablette uygulamayı açarsın, telefon cebindeyken kendiliğinden göndermeye başlar.
- **Bilmediğini biliyormuş gibi yapmaz.** 8 saniyeden eski konum gösterilmez. Sinyal kaybolursa bunu ve nedenini söyler.
- **Müzik ve yerler** bir dokunuş uzakta. Haritanın üstünde de iki düğme kalır.
- **Kendiliğinden biter.** Arabanın elektriği kesildikten yarım dakika sonra bağlantı kapanır, arkada pil harcayan bir şey kalmaz.
- **Gizlilik.** Konumunu bilen iki uygulamanın internet izni yok. Hesap, reklam, analiz ve Google servisi de yok.

| | |
|---|---|
| ![Gece ana ekran](docs/pictures/home-night-tr.png) Gece | ![Kapak, büyük düğmeler, ses ve parlaklık çubukları olan müzik ekranı](docs/pictures/music-tr.png) Müzik |
| ![Altı istasyonu büyük kutular olarak gösteren radyo ekranı](docs/pictures/radio-tr.png) Radyo, isteğe bağlı | ![Bütün yerler, uygulamalar ve ayarlar büyük kutular olarak](docs/pictures/everything-tr.png) "Tümü" |

![Organic Maps, arabanın konumu ve sağ altta uygulamanın iki düğmesi](docs/pictures/map.png)

*Harita: Organic Maps, harita verisi © [OpenStreetMap](https://www.openstreetmap.org/copyright) katkıda bulunanları. Sağ alttaki iki
düğme bu uygulamanın.*

**Resimler nereden geliyor?** Hiçbiri gerçek bir tabletin fotoğrafı değil. Ekranları uygulamanın kendi kodu bir bilgisayarda çizdi. Harita,
gerçek İstanbul haritasında uydurma bir yolculuğu oynatan Android 10 emülatöründen alındı. Ekranlardaki yerler, şarkılar, sanatçılar, istasyonlar ve kapaklar uydurma.
[Resimler nasıl yeniden yapılır](docs/pictures/README.md) (İngilizce).

## Üç uygulama

| | Uygulama | Nereye kurulur | Gereken |
|---|---|---|---|
| <img src="docs/pictures/icon-phone.svg" width="48" alt=""> | **BT GPS Telefon** konumu gönderir | telefon | Android 12 veya üstü |
| <img src="docs/pictures/icon-deck.svg" width="48" alt=""> | **BT GPS Tablet** konumu alır ve haritaya verir | tablet | Android 10 veya üstü, yatay ekran |
| <img src="docs/pictures/icon-radio.svg" width="48" alt=""> | **BT GPS Radyo** internet radyosu çalar, isteğe bağlı | tablet | Android 10 veya üstü ve internet |

Cihazın dili Türkçe ise Türkçe, değilse İngilizce konuşurlar.

## Ne denendi, ne denenmedi?

| | |
|---|---|
| **Gerçek cihazlarda** (Android 10'lu Huawei MatePad T8 ve Poco X7 Pro) | Telefon cepte uyanıp bağlanıyor, tablet konumu kabul ediyor, Organic Maps gösteriyor. İki düğme haritanın üstünde doğru yerde. |
| **Yalnızca emülatörde** | Google servisi olmayan Android 10 ve olan Android 15: Organic Maps, kayıttan oynatılan yolculuğu takip ediyor. |
| **Yalnızca bilgisayarda** | Diğer ekran boyutları, radyo, markalara göre anlatımlar ve simgeler. |
| **Henüz denenmedi** | Hareket eden arabada tam deneme: tüneller, sıcak, arabanın hoparlöründen ses. Başka herhangi bir tablet veya telefon. |

Açık kalanlar [kontrol listesinde](docs/DEVICE_CHECKLIST.md) (İngilizce). Başka bir tablette denersen nasıl gittiğini bir "issue" açarak yaz.

## Kurulum

**Henüz yayımlanmış bir sürüm yok.** Arabadaki denemeden sonra gelecek. O zamana kadar yalnızca deneme (debug) sürümleri var: en son
[CI çalışmasını](https://github.com/order-afk/bt-gps-deck/actions/workflows/ci.yml) aç (GitHub'da oturum açmış olman gerekir), `debug-apks`
dosyasını indir ve şunları kur:

1. Telefona `phone-debug.apk`,
2. Tablete `deck-debug.apk`, radyo da istiyorsan `radio-debug.apk`,
3. Tablete Organic Maps ve içinde gereken haritalar.

Sonra iki cihazı Bluetooth ayarlarından eşleştir, iki uygulamayı da aç ve kurulum adımlarını izle. Eksik olan her şeyi söylerler.

- **Yeni deneme sürümü eskisinin üstüne kurulur.** Önce kaldırma: kaldırmak izinleri ve ayarları da siler.
- **Yayımlanan sürüm, deneme sürümünün üstüne kurulmaz**, çünkü farklı anahtarlarla imzalanırlar. Önce telefondaki ve tabletteki deneme
  uygulamalarını kaldırman gerekir. **Bu, izinlerini ve ayarlarını da siler**: seçilen telefon, kayıtlı yerler, istasyonlar ve sahte konum uygulaması
  seçimi. Yerlerini önceden bir yere yaz, sonra kurulumu baştan yap.
- Üç uygulamayı da aynı yerden al. Tablet uygulaması radyosunu imzasından tanır, yani yayımlanan sürümle deneme sürümü birlikte çalışmaz.

**Her şeyi yola çıkmadan ayarla.** Direksiyondayken tableti yanındakine bırak ya da hiç dokunma.

## Radyo

BT GPS Radyo kuruluysa ve başka bir radyo uygulaması seçilmediyse, tablette büyük kutularla bir "Radyo" ekranı olur. Birkaç Türk istasyonu
baştan hazırdır. Yola çıkmadan önce uygulamanın kendisinde istasyon arayabilir, ekleyebilir, sıralayabilir ve silebilirsin. Liste
[Radio Browser](https://www.radio-browser.info)'dan gelir. Orası bir istasyonun kaç kez çalındığını sayar.

- **Mobil veri harcar**, eğer tablet internete telefon üzerinden bağlıysa: 64 kbit/s'de saatte yaklaşık 29 MB, 128'de 58 MB. Uygulama bunu her
  istasyonda gösterir.
- **Şifresiz http yalnızca radyoda açık.** Birçok istasyon başka bir şey sunmuyor. O ağı işleten kişi ne çaldığını görebilir ve değiştirebilir.
  Arama ise her zaman https kullanır.

## Geliştiriciler için

Derleme, deneme ve sürüm hazırlama adımları [İngilizce README](README.md#for-developers)'de.

## Lisans

Copyright (C) 2026 order-afk

`GPL-3.0-or-later`: GNU Genel Kamu Lisansı 3.0 veya sonraki bir sürümü. Tam metin: [`LICENSE`](LICENSE).
