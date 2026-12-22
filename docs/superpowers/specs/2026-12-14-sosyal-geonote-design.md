# Sosyal GeoNote — Tasarım Belgesi

Tarih: 2026-12-14 · Durum: Onay bekliyor

## 1. Amaç ve neden

GeoNote, **yerlere bağlı bir anı defteri** olacak. İki yüzü var:

- **Günlüğüm:** Kullanıcının gezdiği yerleri ve notlarını tuttuğu kişisel alan. Varsayılan olarak hiç kimse görmez.
- **Keşfet:** Bir yere (ör. Galata Kulesi) gitmeden önce, evden haritada o bölgeye bakıp diğer üyelerin oraya bıraktığı anıları ve deneyimleri okumak. Amaç: **gitmeden önce karar vermeye yardım etmek** ("Akşam mı gideyim? Kuyruk var mı? Kafe değer mi?").

Google yorumlarından farkı: herkes e-postayla üye, içerik puanlama değil deneyim paylaşımı, ve kullanıcının kendi özel günlüğü aynı uygulamada.

## 2. Hedefler

1. E-posta + şifre ile kayıt, giriş, çıkış, "şifremi unuttum".
2. Her notta **"Sadece ben / Herkese açık"** seçimi. Varsayılan: **Sadece ben**.
3. Keşfet ekranı: harita + altında, haritanın görünen bölgesindeki herkese açık anıların listesi. Harita açılışta kullanıcının konumuna odaklanır, bu yüzden **yakındaki anılar listenin başında** çıkar. Evden başka bir şehre kaydırarak oranın anıları da okunabilir.
4. Başkasının anısında **"Faydalı buldum"** düğmesi (sayaçlı, kişi başı bir kez, geri alınabilir).
5. **Profil sayfası:** görünen ad, katılma tarihi, herkese açık anıları. Kendi profilinde ayrıca çıkış ve e-posta doğrulama durumu.
6. Herkese açık anılarda **"Şikayet et"**.
7. Günlüğüm bugünkü gibi **internetsiz** çalışmaya devam eder.

## 3. Hedef dışı (ilk sürümde yok)

Yorum yazma, takip etme, fotoğraf, bildirim, görünen ad değiştirme, hesap silme, uygulama kapalıyken arka planda senkron (`SyncWorker`), web sürümü.

- **Fotoğraf** ertelendi, çünkü Firebase Storage yeni projelerde ücretli (Blaze) plan istiyor.
- **Hesap silme**, uygulama Play Store'a çıkmadan önce zorunlu hâle gelir; o zaman ele alınacak.

## 4. Asla olmaması gerekenler (anti-hedefler)

- "Sadece ben" bir notun başka bir kullanıcıya **herhangi bir yoldan** görünmesi. Kontrolün yalnızca uygulamada değil, sunucu kurallarında da yapılması gerekiyor.
- Bir kullanıcının e-posta adresinin başkalarına görünmesi.
- Mevcut çalışan akışların bozulması: not ekleme/düzenleme/silme, konum alma, harita, internetsiz kayıt.
- Kullanıcının mevcut notlarının kaybolması.

## 5. Kısıtlar

- Mevcut paket yapısı, sınıf adları ve XML id'leri korunur; sadece ekleme yapılır. Bilinçli istisnalar: Room şeması (v1→v2, veri kaybetmeden migration), nav graph başlangıç ekranı, `activity_main.xml`'e alt menü eklenmesi.
- **MVVM (kullanıcının şartı):** Her yeni ekranın kendi `@HiltViewModel`'i olur (`AuthViewModel`, `DiscoverViewModel`, `PublicNoteViewModel`, `ProfileViewModel`). Fragment'lar Firebase'e veya Room'a doğrudan dokunmaz; sadece ViewModel'in `StateFlow` durumlarını gözler ve kullanıcı olaylarını ViewModel'e iletir. ViewModel'ler veriye repository arayüzleri üzerinden erişir: mevcut `GeoNoteRepository` ve yeni `AuthRepository`, `DiscoverRepository`. Repository'ler data source'ları kullanır. Ekran durumları mevcut `NoteState` gibi sealed class'larla modellenir.
- Hilt **kapt** ile kalır. Kotlin 2.0.21, AGP 8.10.1, Firebase BOM 33.2.0.
- Firebase **ücretsiz (Spark)** planı: Cloud Functions ve Storage yok. Bütün güvenlik Firestore kurallarıyla sağlanır.
- Firestore'da bileşik indeks gerekiyor. Kullanıcı bunu konsoldan oluşturacak; adım adım anlatılacak.

## 6. Yaklaşımlar

| | Yaklaşım | Artı | Eksi |
|---|---|---|---|
| **A (seçildi)** | Tek `notes` koleksiyonu; her notta `ownerId` + `visibility`; erişimi Firestore kuralları korur | Görünürlük tek alanda: "gizli" yapıldığı an sunucuda da gizli. Yedek korunur. | Kuralların dikkatli yazılması gerekiyor |
| B | `users/{uid}/notes` + ayrı `publicNotes` kopyası | Kurallar basit | İki yere yazma; kopyayı silmeyi unutmak = gizli anının sızması |
| C | Gizli notlar sadece telefonda | En basit | Cihaz değişince günlük kaybolur |

**Konum sorgusu:** geohash (`com.firebase:geofire-android-common`) ile görünen harita bölgesine göre sorgu (seçildi). Alternatif, tüm herkese açık notları indirip telefonda süzmek; ölçeklenmediği için elendi.

Kullanıcı nasıl yapılacağını bana bıraktı; A + geohash benim seçimim.

## 7. Veri modeli

### Firestore

**`users/{uid}`**
- `displayName: String` (2–30 karakter, kayıtta alınır, benzersiz olmak zorunda değil)
- `createdAt: Long`

**`notes/{noteId}`** (mevcut alanlar + yeniler)
- `id, title, description, latitude, longitude, timestamp` (mevcut)
- `ownerId: String`
- `ownerName: String` (profil adının kopyası; listede her not için ayrı profil okuması yapmamak için)
- `visibility: "private" | "public"`
- `geohash: String`
- `helpfulCount: Long` (sahibi asla yazmaz; yoksa 0 kabul edilir)

**`notes/{noteId}/helpful/{uid}`** — `createdAt: Long`. Bir kullanıcının bir notu faydalı bulduğunu kaydeder.

**`reports/{autoId}`** — `noteId, reporterId, reason, createdAt`. Yalnızca oluşturulabilir; Firebase konsolundan incelenir.

### Room (v1 → v2)

`NoteEntity`'ye iki alan eklenir: `ownerId: String = ""` ve `isPublic: Boolean = false`.

`Migration(1, 2)`:
- `ALTER TABLE` ile iki sütun eklenir (varsayılanlar `''` ve `0`).
- Bütün satırlar `isSynced = 0` yapılır, böylece sahip bilgisiyle yeniden yüklenirler.

**Room sadece kullanıcının kendi notlarını tutar.** Başkalarının anıları Room'a yazılmaz; Keşfet doğrudan Firestore'dan okur. DAO sorguları oturumdaki `ownerId`'ye göre filtreler.

## 8. Kimlik doğrulama

- **Kayıt:** görünen ad + e-posta + şifre (en az 6 karakter). Ardından `users/{uid}` profili oluşturulur ve doğrulama e-postası gönderilir.
- **Giriş / Şifremi unuttum:** `signInWithEmailAndPassword` / `sendPasswordResetEmail`.
- **E-posta doğrulama:** Doğrulanmamış hesap uygulamayı kullanabilir ve gizli not tutabilir. **Herkese açık paylaşım, "Faydalı buldum" ve "Şikayet et" ise doğrulanmış e-posta ister** (benim kararım: e-postası doğrulanmamış hesap bedavaya açıldığı için, bu şart olmazsa "kişi başı bir kez" sınırı kolayca aşılır). Bunu hem arayüz hem kurallar kontrol eder. Profilde "Doğrulama e-postasını tekrar gönder" ve "Doğruladım, yenile" bulunur. "Yenile" önce `reload()`, ardından **`getIdToken(true)`** çağırır. İkinci çağrı şart: Firestore doğrulama bilgisini kimlik jetonundan okur, `reload()` ise jetonu yenilemez.
- **Anonim girişin kaldırılması:** `RemoteDataSourceImpl.ensureSignedIn()` artık anonim giriş yapmaz; kullanıcı yoksa hata fırlatır, mevcut try/catch'e düşer ve not yerelde bekler. Geçiş bitince kullanıcı Firebase konsolunda Anonymous sağlayıcısını kapatır. `linkWithCredential` kullanılmaz; eski notlar aşağıdaki kuralla korunur.
- **Sahipsiz yerel notlar:** `ownerId = ""` olan yerel notlar, girişten sonra o kullanıcıya atanır ve yüklenir. Böylece kullanıcının bugünkü notları kaybolmaz. **Varsayım:** Firebase projesini bugüne kadar yalnızca kullanıcının tek bir test cihazı (emülatör) kullandı. Bu yüzden cihazdaki bütün notlar ona aittir. Aynı projeyi birden çok kişi kullanmış olsaydı, bu adım başkalarının notlarını yanlış kişiye verirdi.
- **Profil önce gelir:** `ownerName` kuralda `users/{uid}.displayName` ile karşılaştırıldığı için, notlar yüklenmeden önce profil belgesinin oluşmuş olması gerekir. Profil kayıt anında oluşturulur. Girişte profil yoksa (ör. kayıt yarıda kaldıysa) kullanıcıdan ad istenir ve not yükleme o zamana kadar bekler.
- **Eski Firestore belgeleri:** sahibi olmayan eski belgeler yeni kurallarda okunamaz. Kullanıcı yeni kuralları yayınlamadan önce konsoldan `notes` koleksiyonunu silecek; notlar telefondan sahip bilgisiyle yeniden yüklenecek.
- **Çıkış:** Gönderilmemiş (`isSynced = 0`) not varsa uyarı gösterilir: "N not henüz buluta gönderilmedi, çıkarsan kaybolacak". Onaylanırsa Room temizlenir ve çıkış yapılır.
- **Giriş sonrası:** Mevcut `downloadMissingNotes()` yalnızca `ownerId == uid` olan notları indirecek şekilde daraltılır.

## 9. Ekranlar ve gezinme

**Alt menü** (`activity_main.xml`, id `bottomNav`): **Günlüğüm | Keşfet | Profil**. Giriş ekranında ve detay ekranlarında gizlenir.

**Başlangıç:** `startDestination` = `authFragment`. Oturum açıksa (anonim değilse) ekran kendini göstermeden Günlüğüm'e geçer ve geri tuşuyla dönülemez (`popUpTo inclusive`).

| Ekran | Durum | İçerik |
|---|---|---|
| `AuthFragment` | mevcut boş sınıf doldurulur | Giriş / Kayıt sekmeleri, şifremi unuttum, hata mesajları Türkçe |
| `NotesFragment` (etiket: "Günlüğüm") | mevcut | Her satırda 🔒/🌍 simgesi. Sağ üstteki harita menüsü kalır (`MapFragment` = kendi notlarımın haritası). |
| `NoteDetailFragment` | mevcut | "Herkese açık" anahtarı (`switchPublic`). E-posta doğrulanmamışsa açılmaz ve açıklama gösterir. |
| `DiscoverFragment` | yeni | Üst yarı harita, alt yarı liste. Harita durunca (`OnCameraIdle`) görünen bölge sorgulanır. Liste harita merkezine uzaklığa göre sıralanır; "Yakın / En faydalı" sıralama seçeneği vardır. Pine veya satıra dokununca anı açılır. Bölgede anı yoksa: "Bu bölgede henüz anı yok". İnternet yoksa: "Keşfet için internet gerekiyor". |
| `PublicNoteFragment` | yeni | Başlık, açıklama, yazar (dokununca profil), tarih, konum, "Faydalı buldum (n)", menüde "Şikayet et". Kendi notunda faydalı düğmesi görünmez. |
| `ProfileFragment` | yeni | `userId` argümanı alır (boşsa kendi profilim). Ad, katılma tarihi, herkese açık anı sayısı ve listesi. Kendi profilimde ayrıca e-posta doğrulama durumu ve "Çıkış yap". |

## 10. Güvenlik kuralları (taslak)

```
rules_version = '2';
service cloud.firestore {
  match /databases/{db}/documents {
    function signedIn() { return request.auth != null; }
    function uid() { return request.auth.uid; }
    function verified() { return request.auth.token.email_verified == true; }
    function okVisibility(d) {
      return d.visibility == 'private' || (d.visibility == 'public' && verified());
    }
    function myName() {
      return get(/databases/$(db)/documents/users/$(uid())).data.displayName;
    }
    function notePath(noteId) {
      return /databases/$(db)/documents/notes/$(noteId);
    }

    match /users/{userId} {
      allow read: if signedIn();
      // Ad değiştirme v1'de yok: sadece oluşturma
      allow create: if signedIn() && uid() == userId
        && request.resource.data.keys().hasOnly(['displayName', 'createdAt'])
        && request.resource.data.displayName is string
        && request.resource.data.displayName.size() >= 2
        && request.resource.data.displayName.size() <= 30;
    }

    match /notes/{noteId} {
      allow read: if signedIn()
        && (resource.data.ownerId == uid() || resource.data.visibility == 'public');

      allow create: if signedIn()
        && request.resource.data.ownerId == uid()
        && request.resource.data.ownerName == myName()
        && request.resource.data.get('helpfulCount', 0) == 0
        && okVisibility(request.resource.data);

      // Sahip: helpfulCount'a dokunmadan günceller
      // Başkası: sadece helpfulCount ±1 (helpful belgesiyle birlikte, batch)
      allow update: if signedIn() && (
        (resource.data.ownerId == uid()
          && request.resource.data.ownerId == uid()
          && request.resource.data.ownerName == myName()
          && request.resource.data.get('helpfulCount', 0) == resource.data.get('helpfulCount', 0)
          && okVisibility(request.resource.data))
        ||
        (resource.data.ownerId != uid()
          && verified()
          && resource.data.visibility == 'public'
          && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['helpfulCount'])
          && (
            (request.resource.data.helpfulCount == resource.data.get('helpfulCount', 0) + 1
              && existsAfter(/databases/$(db)/documents/notes/$(noteId)/helpful/$(uid()))
              && !exists(/databases/$(db)/documents/notes/$(noteId)/helpful/$(uid())))
            ||
            (request.resource.data.helpfulCount == resource.data.get('helpfulCount', 0) - 1
              && !existsAfter(/databases/$(db)/documents/notes/$(noteId)/helpful/$(uid()))
              && exists(/databases/$(db)/documents/notes/$(noteId)/helpful/$(uid())))
          ))
      );

      allow delete: if signedIn() && resource.data.ownerId == uid();

      // helpful belgesi ancak üst notun sayacı aynı batch'te ±1 değişiyorsa yazılabilir/silinebilir.
      // Böylece "oluştur + sayacı artır, sonra belgeyi tek başına sil" döngüsüyle sayaç şişirilemez.
      match /helpful/{userId} {
        allow read: if signedIn();
        allow create: if signedIn() && uid() == userId && verified()
          && get(notePath(noteId)).data.visibility == 'public'
          && get(notePath(noteId)).data.ownerId != uid()
          && getAfter(notePath(noteId)).data.helpfulCount
             == get(notePath(noteId)).data.get('helpfulCount', 0) + 1;
        allow delete: if signedIn() && uid() == userId
          && getAfter(notePath(noteId)).data.helpfulCount
             == get(notePath(noteId)).data.get('helpfulCount', 0) - 1;
      }
    }

    match /reports/{reportId} {
      allow create: if signedIn() && verified()
        && request.resource.data.reporterId == uid();
    }
  }
}
```

**Kurallarla ilgili kod notları:**
- Sahip, notu **merge ile ve `helpfulCount` alanı olmadan** yazar. Mevcut `set(note)` çağrısı `set(map, SetOptions.merge())` olur; bu sayede sayaç ezilmez.
- Keşfet sorgusu kurallara uyması için mutlaka `whereEqualTo("visibility", "public")` içermelidir. Kurallar filtre değildir; filtresiz sorgu reddedilir.
- Günlüğüm indirmesi `whereEqualTo("ownerId", uid)` ile yapılır.
- Bileşik indeks: `notes` → `visibility ASC, geohash ASC`. Profil listesi için: `ownerId ASC, visibility ASC, timestamp DESC`.

## 11. Bilinen sınırlar

- Not silinince altındaki `helpful` belgeleri kalır (Cloud Functions yok). Zararsızdır; sadece yer kaplar.
- Not gizliye çevrilince başkaları onu göremez, dolayısıyla "faydalı" işaretlerini de geri alamazlar. Sayaç ve işaretler donar ama birbiriyle tutarlı kalır; not yeniden açılınca kaldığı yerden devam eder.
- Görünen ad notlara kopyalanır. Ad değiştirme v1'de olmadığı için (kural sadece oluşturmaya izin veriyor) tutarsızlık oluşmaz.
- Keşfet listesi bölge başına en fazla 50 not yükler. Geohash sorguları sonuçları geohash sırasıyla döndürür; "Yakın / En faydalı" sıralaması bu yüklenmiş notlar üzerinde telefonda yapılır. Yoğun bir bölgede en faydalı not ilk 50'nin dışında kalabilir; kullanıcı yakınlaştırdıkça bölge küçülür ve not görünür.
- Şikayetler konsoldan elle incelenir; otomatik gizleme yok.

## 12. Doğrulama

- Her aşamadan sonra `assembleDebug`.
- Emülatörde iki test hesabıyla (hesapları kullanıcının onayıyla oluşturacağız):
  - A'nın gizli notu B'nin Keşfet'inde ve profilinde **görünmez**.
  - A notu herkese açık yapınca B görür; tekrar gizli yapınca B'den kaybolur.
  - B "faydalı buldum" der, sayaç 1 olur; geri alınca 0 olur; A kendi notunu faydalı bulamaz.
  - "Doğruladım, yenile"den hemen sonra herkese açık paylaşım sunucuda kabul edilir (jeton yenilendi mi kontrolü).
  - Doğrulanmamış hesap herkese açık paylaşamaz (arayüz ve sunucu).
  - Room v1 → v2 geçişinde mevcut notlar kaybolmaz ve girişten sonra kullanıcıya atanır.
  - İnternet kapalıyken Günlüğüm'e not eklenir, internet gelince yüklenir (mevcut test tekrarı).
  - Çıkış → başka hesapla giriş: önceki kullanıcının notları görünmez.

## 13. Uygulayıcıya bırakılanlar

Ekran yerleşimlerinin ayrıntıları, renkler ve simgeler, yeni sınıfların paket içindeki yerleşimi (mevcut `ui/<ekran>` düzeni izlenir), hata metinlerinin tam ifadesi, geohash hassasiyeti, liste sayfalama limiti (başlangıç: bölge başına 50 not).
