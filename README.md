# GeoNote

**English summary:** GeoNote is an Android travel-journal app. You pin memories (notes with a title, text and location) to a map, keep them private or share them publicly, and discover other travelers' public memories around you on a map. Built with Kotlin, MVVM, Hilt, Room (offline-first), Firebase Auth + Firestore and Google Maps. UI is in Turkish.

GeoNote, seyahat günlüğü tutmanı sağlayan bir Android uygulamasıdır. Gittiğin yerlere anılar bırakır, istersen özel tutar istersen herkese açarsın; Keşfet sekmesinde çevrendeki diğer gezginlerin herkese açık anılarını harita üzerinde görürsün.

## Özellikler
- **Günlüğüm:** Anılarını konumuyla birlikte kaydet; internet olmasa da çalışır, bağlanınca bulutla eşitlenir (Room + Firestore).
- **Kapak fotoğrafı:** Her anıya bir fotoğraf. Yüklenmeden küçültülür, içindeki konum bilgisi (EXIF) silinir.
- **Herkese açık / özel anılar:** Her anı için görünürlük seç.
- **Keşfet:** Harita ve uydu görünümü, bölgeye göre herkese açık anılar, "işe yaradı / yaramadı" oyları ve şikâyet.
- **Engelleme:** İki taraf da birbirinin anılarını görmez; istediğin zaman geri al.
- **İçerik denetimi:** Türkçe uygunsuz kelime süzgeci (uygulama + Firestore kuralları), şüpheli paylaşımlar için yönetici onayı, anı ve kişi şikâyeti.
- **Paylaşma:** Herkese açık anıyı görsel kart olarak başka uygulamalara gönder (koordinat paylaşılmaz).
- **Karanlık mod:** Sistem ayarını izler; harita da koyulaşır.
- **Profil:** Biyografi, şehir, ilgi alanları, fotoğraf; Instagram, X, TikTok ve Facebook bağlantıları (herkese açık ya da gizli tercihi).
- **E-posta doğrulama:** Anıyı herkese açmak ve oy vermek için e-posta doğrulaması gerekir.
- **Hesap silme:** Profil → Profili Düzenle → "Hesabımı sil" ile anılar, profil ve sosyal bağlantılar kalıcı silinir.
- Çevrimdışı mod: Keşfet'te görülen anılar önbellekten açılır (oy verme kapalıdır).

## Ekran görüntüleri
| Profil | Keşfet | Alt menü |
|---|---|---|
| ![Profil](docs/screenshots/profil.png) | ![Keşfet](docs/screenshots/kesfet.png) | ![Alt menü](docs/screenshots/alt-menu.png) |

| Herkese açık anı | Seyahat göstergesi | Yeni anı |
|---|---|---|
| ![Anı](docs/screenshots/herkese-acik-ani.png) | ![Yükleniyor](docs/screenshots/seyahat-yukleniyor.png) | ![Yeni anı](docs/screenshots/yeni-ani.png) |

## Teknolojiler
Kotlin · AndroidX (ViewBinding, Navigation, Material 3) · Hilt (kapt) · Room · Coroutines/Flow · Firebase Auth & Cloud Firestore · Crashlytics (yalnız yayın sürümü) · Google Maps SDK · GeoFire (geohash sorguları)

## Mimari
MVVM: `ui/` (Fragment + ViewModel, durum `StateFlow`), `data/repository` (arayüz + `Impl`), `data/datasource` (yerel: Room, uzak: Firestore), `di/` (Hilt modülleri). Fragment'lar Firebase/Room'a doğrudan dokunmaz; tüm erişim depolar üzerindendir. Notlar önce Room'a yazılır, ardından Firestore'a senkronlanır (offline-first). Birim testler ViewModel ve saf mantığı sahte (fake) depolarla sınar.

## Kurulum
1. Depoyu klonla, Android Studio (JDK 17+) ile aç.
2. [Firebase konsolunda](https://console.firebase.google.com) kendi projeni oluştur; Authentication'da **E-posta/Şifre**'yi ve **Cloud Firestore**'u etkinleştir; uygulamanı kendi paket adınla ekleyip `google-services.json` dosyasını `app/` klasörüne koy (kendi projene aittir; ortak bir depoya koyma).
3. `local.properties` dosyasına Google Maps anahtarını ekle: `MAPS_API_KEY=...`
4. `firestore.rules` dosyasının içeriğini Firebase konsolunda **Firestore → Kurallar**'a yayımla. Keşfet sorgusu için gereken bileşik dizinleri (index) Logcat'teki bağlantıdan oluştur.
5. Çalıştır: `./gradlew :app:installDebug`

### Yayın (release) derlemesi
En kolayı: PowerShell'de `./tools/imzala.ps1` (anahtarı oluşturur, imzalı AAB üretir). Elle yapmak için proje köküne `keystore.properties` oluştur (şablon: `keystore.properties.example`; `storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Dosya yoksa release imzasız derlenir. Ardından: `./gradlew :app:bundleRelease`. `*.jks`, `*.keystore` ve `keystore.properties` git'e girmez. Uygulama kimliği `app/build.gradle.kts` içinde tek yerde (`appId`) tanımlıdır; yayından önce `google-services.json` ile birlikte güncelle.

## Testler
```
./gradlew :app:testDebugUnitTest
```

## Gizlilik ve mağaza görselleri
- [Gizlilik politikası](docs/gizlilik.html) ve [kullanım koşulları](docs/kosullar.html) (GitHub Pages ile yayımlanır).
- [Google Play yayın rehberi](docs/store/YAYIN.md): mağaza metinleri, veri güvenliği formu, adımlar.
- Mağaza görselleri: ham ekranları `docs/store/ham/` klasörüne koy, Git Bash'te `bash docs/store/uret.sh` çalıştır; sonuç `docs/store/cikti/` klasörüne yazılır.

## Lisans

MIT — ayrıntılar için [LICENSE](LICENSE) dosyasına bak.
