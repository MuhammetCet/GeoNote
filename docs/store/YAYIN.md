# Google Play yayın rehberi

## 1. Yayından önce
- [ ] Firebase konsolunda güncel `firestore.rules` yayınlandı.
- [ ] Google Cloud'da Maps anahtarı `com.muhammetcett0.geonote` paketine ve şu SHA-1'lere kısıtlı: geliştirme anahtarı, yükleme anahtarı, **Play uygulama imzalama anahtarı** (Play Console → Uygulama bütünlüğü). Sonuncusu eksikse mağazadan inen uygulamada harita boş görünür.
- [ ] Play uygulama imzalama anahtarının SHA-1'i Firebase proje ayarlarına da eklendi.
- [ ] Gizlilik ve koşullar sayfaları tarayıcıda açılıyor.
- [ ] Uygunsuz deneme anıları silindi.
- [ ] `./tools/imzala.ps1` ile imzalı paket üretildi: `app/build/outputs/bundle/release/app-release.aab`.
- [ ] `release-key.jks` ve şifresi yedeklendi.

Her yeni sürümde `app/build.gradle.kts` içindeki `versionCode` bir artırılır.

## 2. Mağaza metinleri
**Uygulama adı:** GeoNote: Seyahat Günlüğü

**Kısa açıklama:** Gezdiğin yerlere anılar bırak, haritada gör, yeni yerler keşfet.

**Tam açıklama:**

> GeoNote, gezdiğin yerlerin haritalı anı defteridir.
>
> Bir yere gittiğinde birkaç cümle yaz, fotoğrafını ekle; GeoNote anını haritadaki yerine koysun.
>
> • Günlüğüm: Anıların konumu ve fotoğrafıyla tek yerde. İnternet yokken de yazabilirsin, bağlanınca buluta kaydedilir.
> • Harita: Bütün anılarını haritada gör, uydu görünümüne geç.
> • Gizlilik sende: Her anı önce yalnızca sana görünür. İstersen herkese açarsın.
> • Keşfet: Bir yer ara, diğer gezginlerin orada yazdıklarını oku, faydalı bulduklarını işaretle.
> • Paylaş: Herkese açık anını güzel bir kart olarak arkadaşlarına gönder.
> • Profil: İlgi alanlarını, şehrini ve sosyal medya hesaplarını ekle; hesaplarını kimin göreceğini sen seç.
> • Karanlık mod.
>
> Uygunsuz anıları şikâyet edebilir, istemediğin kullanıcıları engelleyebilirsin. Hesabını ve verilerini uygulamadan silebilirsin.

**Kategori:** Seyahat ve yerel · **Görseller:** `cikti/ikon-512.png`, `cikti/tanitim-1024x500.png`, en az 2 telefon ekranı.

**Gizlilik politikası:** https://muhammetcet.github.io/GeoNote/gizlilik.html
**Hesap silme bağlantısı:** https://muhammetcet.github.io/GeoNote/gizlilik.html#silme

## 3. Uygulama içeriği formları
- **Reklam:** Yok.
- **Uygulama erişimi:** Giriş gerekir. İnceleme ekibi için e-postası doğrulanmış ayrı bir deneme hesabı aç, bilgilerini buraya değil Play Console'a yaz.
- **Hedef kitle:** 13 yaş ve üzeri.
- **İçerik derecelendirmesi:** Kullanıcılar içerik paylaşır: evet. Konum başkalarıyla paylaşılır: evet. Şikâyet (anı ve kişi), iki yönlü engelleme ve yayın öncesi içerik denetimi: var.

### Veri güvenliği
Aktarımda şifreleme: evet. Silme isteği: evet. Üçüncü taraflarla paylaşım: hayır (Firebase hizmet sağlayıcıdır).

| Veri türü | Toplanır | Zorunlu mu | Amaç |
|---|---|---|---|
| Ad (görünen ad) | Evet | Zorunlu | Uygulama işlevi, hesap |
| E-posta | Evet | Zorunlu | Hesap yönetimi |
| Kullanıcı kimlikleri | Evet | Zorunlu | Uygulama işlevi, hesap |
| Diğer kişisel bilgiler (şehir, ilgi alanı, sosyal medya adı) | Evet | İsteğe bağlı | Uygulama işlevi |
| Kesin ve yaklaşık konum | Evet | İsteğe bağlı | Uygulama işlevi |
| Fotoğraflar | Evet | İsteğe bağlı | Uygulama işlevi |
| Diğer kullanıcı içeriği (anılar) | Evet | İsteğe bağlı | Uygulama işlevi |
| Uygulama etkileşimleri (oylar) | Evet | İsteğe bağlı | Uygulama işlevi |
| Çökme günlükleri | Evet | Zorunlu | Analiz |
| Cihaz ya da diğer kimlikler (kurulum kimliği) | Evet | Zorunlu | Analiz |

## 4. Yayın adımları
1. Play Console'da geliştirici hesabı aç, kimliğini doğrula.
2. Uygulamayı oluştur: Türkçe, uygulama, ücretsiz.
3. Yukarıdaki metinleri ve formları doldur.
4. AAB'yi önce **iç teste** yükle, telefonunda haritayı ve girişi dene.
5. 13 Kasım 2023'ten sonra açılan kişisel hesaplarda **kapalı test** zorunlu: en az 12 kişi, 14 gün kesintisiz.
6. Süre dolunca üretim erişimi iste, onaydan sonra yayınla.

Yayından sonra Firestore'daki `reports` koleksiyonunu düzenli kontrol et.

## Yönetici hesabı

Firebase konsolu → Firestore → Data: `admins` koleksiyonunda belge kimliği **senin kullanıcı UID'in** olan bir belge oluştur (UID: Authentication → Users). Alan olarak `not: "yönetici"` yeterli. Bu hesapla girince Profil'de **Yönetim** düğmesi çıkar. Bildirim gönderilmez; bekleyenleri düzenli kontrol et.

Kelime listesini değiştirirsen `ContentFilter.kt` ve `firestore.rules` birlikte değişmeli, kurallar yeniden yayınlanmalı.
