# Sosyal GeoNote Uygulama Planı

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Hedef:** GeoNote'a e-posta ile üyelik, not başına "Sadece ben / Herkese açık" seçimi, haritalı Keşfet ekranı, "Faydalı buldum", şikayet ve profil sayfası eklemek. Mevcut internetsiz günlük akışı korunacak.

**Mimari:** MVVM. Fragment → `@HiltViewModel` (`StateFlow` + sealed state) → repository arayüzü → data source (Room / Firestore / FirebaseAuth). Firestore'da tek `notes` koleksiyonu; her notta `ownerId` ve `visibility` alanları var, erişimi güvenlik kuralları korur. Room yalnızca oturumdaki kullanıcının kendi notlarını tutar. Keşfet doğrudan Firestore'dan geohash sorgusuyla okur.

**Teknoloji:** Kotlin 2.0.21, AGP 8.10.1, Hilt 2.51.1 (kapt), Room 2.7.2, Navigation 2.7.7 + SafeArgs, ViewBinding/DataBinding, Firebase BOM 33.2.0 (Auth, Firestore), `com.firebase:geofire-android-common:3.2.0`, Google Maps 19.0.0, JUnit 4 + `kotlinx-coroutines-test:1.7.3`.

**Spec:** `docs/superpowers/specs/2026-12-14-sosyal-geonote-design.md`. Her görevden önce ilgili bölümü okuyun. Güvenlik kurallarının tam metni spec §10'dadır.

## Global Kısıtlar

- Mevcut paketler, sınıf adları, XML id'leri ve state/event adları **değiştirilmez**. Yalnızca eklenir. Spec §5'te sayılan istisnalar: Room v1→v2, `startDestination`, `activity_main.xml`'e `bottomNav`.
- **MVVM:** Fragment'lar Firebase'e ve Room'a doğrudan dokunmaz. Her yeni ekranın kendi `@HiltViewModel`'i olur.
- Hilt **kapt** ile kalır, KSP'ye geçilmez.
- Kullanıcıya görünen bütün metinler **Türkçe**.
- Varsayılan görünürlük **Sadece ben** (`isPublic = false`, `visibility = "private"`).
- Herkese açık paylaşım, "Faydalı buldum" ve "Şikayet et" **doğrulanmış e-posta** ister.
- Görünen ad 2–30 karakter, sonradan değiştirilemez. E-posta hiçbir ekranda başka kullanıcıya gösterilmez.
- Keşfet bölge başına en fazla **50** not yükler.
- Firestore'a sahip yazarken: `SetOptions.merge()`, haritada `helpfulCount` **yok**.
- Derleme ortamı (Git Bash): `export JAVA_HOME="$HOME/.jdks/jbr-21.0.11"`. Derleme: `./gradlew :app:assembleDebug --console=plain`. Birim test: `./gradlew :app:testDebugUnitTest --console=plain`. Cihaz testi: `./gradlew :app:connectedDebugAndroidTest --console=plain` (emülatör `Pixel_5` açık olmalı).

## Review Focus

1. **Aynı cihazda kullanıcı değişimi:** A çıkış yapıp B giriş yapınca A'nın hiçbir notu B'nin Günlüğüm'ünde görünmemeli. Test: Görev 5'teki `signOut_clearsLocalNotes`.
2. **Herkese açık bir notu gizliye çevirmek:** Not yeniden yüklenmeli (`isSynced = false`) ve sunucuya `visibility = "private"` gitmeli. Test: Görev 5'teki `editingNote_resetsSyncAndSendsNewVisibility`.
3. **Konumsuz (0,0) not:** Herkese açık yapılamamalı, yoksa Keşfet'te okyanusun ortasında çıkar. Test: Görev 6'daki `publicWithoutLocation_isRejected`.
4. **Keşfet internetsizken:** Çökme olmamalı; "Keşfet için internet gerekiyor" mesajı gösterilmeli. Test: Görev 9'daki `areaError_showsOfflineMessage`.
5. **"Faydalı buldum"a hızlı çift dokunma:** İkinci dokunuş, ilk istek bitmeden işlenmemeli; aksi hâlde kurallar batch'i reddeder ve sayaç arayüzde kayar. Test: Görev 10'daki `toggleHelpful_ignoresTapWhileInFlight`.

---

### Task 0 (Görev 0): Git deposu ve test bağımlılıkları

Proje şu an git deposu değil. Her görevden sonra commit atabilmek ve inceleyicinin farkı görebilmesi için depo oluşturulur.

**Dosyalar:**
- Oluştur: `.gitignore` (Android standart: `/build`, `/app/build`, `.gradle/`, `local.properties`, `.idea/`, `*.iml`, `.kotlin/`)
- Değiştir: `app/build.gradle.kts`

- [x] **Adım 1:** `git init`, `.gitignore`'ı yaz, `git add -A && git commit -m "chore: mevcut durum"`.
  - `app/google-services.json` commit'e girer; bu dosya gizli anahtar sayılmaz.
  - Firebase/Maps API anahtarı manifest'te duruyor; bu da commit'e girer. Depo bu aşamada **yalnızca yerel**, hiçbir yere push edilmez.
- [x] **Adım 2:** `app/build.gradle.kts` dosyasına ekle:
  - `implementation("com.firebase:geofire-android-common:3.2.0")`
  - `testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")`
  - `androidTestImplementation("androidx.room:room-testing:2.7.2")`
- [x] **Adım 3:** `app/src/test/java/com/example/geonote/MainDispatcherRule.kt`: `Dispatchers.setMain(UnconfinedTestDispatcher())` / `resetMain()` yapan JUnit `TestWatcher`.
- [x] **Adım 4:** Doğrulama: `./gradlew :app:assembleDebug :app:testDebugUnitTest` → `BUILD SUCCESSFUL`.
- [x] **Adım 5:** Commit: `chore: test bağımlılıkları ve geofire`.

### Task 1 (Görev 1): Model alanları ve dönüştürücüler

**Dosyalar:**
- Değiştir: `app/src/main/java/com/example/geonote/data/model/NoteEntity.kt`, `data/model/NoteNetwork.kt`
- Test: `app/src/test/java/com/example/geonote/data/model/NoteMappingTest.kt`

**Arayüzler (sonraki görevler bunlara dayanır):**
- `NoteEntity` sonuna eklenir: `val ownerId: String = ""`, `val isPublic: Boolean = false`.
- `NoteNetwork` sonuna eklenir (hepsi varsayılanlı): `val ownerId: String = ""`, `val ownerName: String = ""`, `val visibility: String = "private"`, `val geohash: String = ""`, `val helpfulCount: Long = 0`.
- `fun NoteEntity.toNetwork(ownerName: String = ""): NoteNetwork`. `visibility` değeri `isPublic`'ten türetilir. `geohash = GeoFireUtils.getGeoHashForLocation(GeoLocation(lat, lng))`.
- `fun NoteNetwork.toEntity(isSynced: Boolean = true): NoteEntity`. `isPublic = visibility == "public"`, `ownerId` aktarılır.
- `fun NoteNetwork.toOwnerWriteMap(): Map<String, Any>`. `helpfulCount` **hariç** bütün alanları döndürür.

- [ ] **Adım 1: Başarısız testleri yaz**

```kotlin
@Test fun toNetwork_publicNote_setsVisibilityAndGeohash() {
    val n = NoteEntity(id = "1", title = "t", description = "d", latitude = 41.0256, longitude = 28.9742,
        ownerId = "u1", isPublic = true).toNetwork(ownerName = "Ayşe")
    assertEquals("public", n.visibility); assertEquals("u1", n.ownerId); assertEquals("Ayşe", n.ownerName)
    assertTrue(n.geohash.startsWith("sxk9"))
}
@Test fun toNetwork_defaultIsPrivate() { /* isPublic verilmez → visibility == "private" */ }
@Test fun toEntity_mapsVisibilityOwnerAndSyncFlag() { /* visibility "public" → isPublic true, ownerId korunur, isSynced true */ }
@Test fun ownerWriteMap_excludesHelpfulCount() {
    val m = NoteNetwork(id = "1", helpfulCount = 5).toOwnerWriteMap()
    assertFalse(m.containsKey("helpfulCount")); assertEquals("1", m["id"])
}
```

- [ ] **Adım 2:** `./gradlew :app:testDebugUnitTest --tests "*NoteMappingTest*"` → derleme hatasıyla FAIL.
- [ ] **Adım 3:** Yukarıdaki arayüzleri uygula. `NoteEntity` için Room şeması bu görevde değişir; derlemenin geçmesi için `GeoNoteDataBase.version` **bu görevde değil, Görev 2'de** artırılır. Bu yüzden testler derlenir, ama uygulama Görev 2'ye kadar emülatöre kurulmaz.
- [ ] **Adım 4:** Testler PASS.
- [ ] **Adım 5:** Commit: `feat: not sahipliği ve görünürlük alanları`.

### Task 2 (Görev 2): Room v2 geçişi ve kullanıcıya göre DAO

**Dosyalar:**
- Oluştur: `data/local/Migrations.kt`
- Değiştir: `data/local/GeoNoteDataBase.kt`, `data/local/GeoNoteDao.kt`, `data/datasource/local/LocalDataSource.kt` + `Impl`, `di/AppModule.kt`
- Test: `app/src/androidTest/java/com/example/geonote/data/local/MigrationTest.kt`

**Arayüzler:**
- `val MIGRATION_1_2: Migration`. İçeriği:
  - `ALTER TABLE notes_table ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''`
  - `ALTER TABLE notes_table ADD COLUMN isPublic INTEGER NOT NULL DEFAULT 0`
  - `UPDATE notes_table SET isSynced = 0`
- `GeoNoteDataBase` `version = 2`. `AppModule.provideGeoNoteDataBase` içine `.addMigrations(MIGRATION_1_2)` eklenir.
- DAO'da **mevcut metotlar kalır**; yanlarına eklenir:
  - `fun getNotesByOwner(ownerId: String): Flow<List<NoteEntity>>` (timestamp DESC)
  - `suspend fun getUnsyncedNotesByOwner(ownerId: String): List<NoteEntity>`
  - `suspend fun claimOrphanNotes(ownerId: String)`: `UPDATE ... SET ownerId=:ownerId, isSynced=0 WHERE ownerId=''`
  - `suspend fun countUnsynced(ownerId: String): Int`
  - `suspend fun deleteAllNotes()`
- `LocalDataSource`'a aynı imzalarla eklenir.

- [ ] **Adım 1: Başarısız testi yaz.** `migration1to2_keepsNotesAndResetsSync`:
  - Sürüm 1 şemasıyla ham bir SQLite dosyası oluştur. `CREATE TABLE`'ı derlenmiş `GeoNoteDataBase_Impl`'deki v1 tanımından kopyala, `PRAGMA user_version = 1`.
  - Tabloya `isSynced = 1` olan bir satır ekle.
  - Dosyayı `Room.databaseBuilder(...).addMigrations(MIGRATION_1_2)` ile aç.
  - Beklenen: satır duruyor, `ownerId == ""`, `isPublic == false`, `isSynced == false`.
  - İkinci test, `claimOrphanNotes_assignsOnlyOwnerless`: sahibi olmayan not `"u1"`e atanır, `"u2"`ye ait not değişmez.
- [ ] **Adım 2:** `connectedDebugAndroidTest --tests` filtresiyle çalıştır → FAIL.
- [ ] **Adım 3:** Arayüzleri uygula.
- [ ] **Adım 4:** Testler PASS. Uygulamayı emülatöre kur ve aç: mevcut 3 not listede duruyor olmalı (Günlüğüm henüz filtrelemiyor).
- [ ] **Adım 5:** Commit: `feat: Room v2 geçişi`.

### Task 3 (Görev 3): Kimlik doğrulama veri katmanı

**Dosyalar:**
- Oluştur: `data/model/UserProfile.kt`, `data/repository/AuthRepository.kt`, `data/repository/AuthRepositoryImpl.kt`, `data/repository/AuthErrors.kt`
- Değiştir: `di/BindingModule.kt` (`bindAuthRepository`), `data/datasource/remote/RemoteDataSourceImpl.kt` (`ensureSignedIn` artık anonim giriş yapmaz; `auth.currentUser == null` ise `IllegalStateException("Oturum yok")`)
- Test: `app/src/test/java/com/example/geonote/data/repository/AuthErrorsTest.kt`

**Arayüzler:**
- `data class UserProfile(val uid: String = "", val displayName: String = "", val createdAt: Long = 0)`
- `interface AuthRepository`:
  - `val currentUserId: String?`: anonim kullanıcı için `null` döner.
  - `val isEmailVerified: Boolean`
  - `suspend fun register(displayName: String, email: String, password: String): Result<Unit>`: hesap oluşturur → `users/{uid}`'e `{displayName, createdAt}` yazar → doğrulama e-postası gönderir.
  - `suspend fun login(email: String, password: String): Result<Unit>`
  - `suspend fun sendPasswordReset(email: String): Result<Unit>`
  - `suspend fun resendVerification(): Result<Unit>`
  - `suspend fun refreshVerification(): Result<Boolean>`: `reload()` **ve ardından** `getIdToken(true)` çağırır, `isEmailVerified` döndürür.
  - `suspend fun getProfile(uid: String): UserProfile?`
  - `suspend fun myDisplayName(): String?`: oturumdaki kullanıcının profil adı; bellekte önbelleklenir.
  - `suspend fun createProfile(displayName: String): Result<Unit>`: `users/{uid}` belgesini yazar. `register` bunu kullanır; profili eksik hesaplar da (Görev 4) bunu çağırır.
  - `fun signOut()`
- `fun authErrorMessage(errorCode: String?): String`. `FirebaseAuthException.errorCode` değerini Türkçe mesaja çevirir.

- [ ] **Adım 1: Başarısız testi yaz.** Bu kodların her biri için beklenen mesajı test et:

| Kod | Mesaj |
|---|---|
| `ERROR_INVALID_EMAIL` | "Geçerli bir e-posta adresi girin." |
| `ERROR_EMAIL_ALREADY_IN_USE` | "Bu e-posta ile zaten bir hesap var." |
| `ERROR_WEAK_PASSWORD` | "Şifre en az 6 karakter olmalı." |
| `ERROR_INVALID_CREDENTIAL`, `ERROR_WRONG_PASSWORD`, `ERROR_USER_NOT_FOUND` | "E-posta veya şifre hatalı." |
| `ERROR_TOO_MANY_REQUESTS` | "Çok fazla deneme yapıldı, biraz sonra tekrar deneyin." |
| `null` ve bilinmeyen kodlar | "Bir hata oluştu, internet bağlantınızı kontrol edin." |

- [ ] **Adım 2:** FAIL.
- [ ] **Adım 3:** Uygula. `AuthRepositoryImpl` constructor'ı: `Lazy<FirebaseAuth>`, `Lazy<FirebaseFirestore>`. Mevcut `RemoteDataSourceImpl` deseni izlenir.
- [ ] **Adım 4:** PASS + `assembleDebug`.
- [ ] **Adım 5:** Commit: `feat: e-posta kimlik doğrulama repository'si`.

### Task 4 (Görev 4): Giriş/Kayıt ekranı

**Dosyalar:**
- Değiştir: `ui/auth/AuthViewModel.kt`, `ui/auth/AuthFragment.kt` (boş sınıflar doldurulur), `res/navigation/nav_graph.xml`
- Oluştur: `ui/auth/AuthState.kt`, `res/layout/fragment_auth.xml`
- Test: `app/src/test/java/com/example/geonote/ui/auth/AuthViewModelTest.kt` (+ `FakeAuthRepository` aynı test paketinde)

**Arayüzler:**
- `sealed class AuthState { Idle; Loading; LoggedIn; NeedsProfile; Message(val text: String); Error(val message: String) }`
- Girişten sonra `getProfile(uid) == null` ise state `NeedsProfile` olur. Ekran yalnızca ad alanını ve "Devam" düğmesini gösterir; `fun completeProfile(displayName)` → `createProfile` → `LoggedIn` (spec §8: profil önce gelir).
- `AuthViewModel @Inject constructor(authRepository: AuthRepository)`:
  - `val state: StateFlow<AuthState>`
  - `fun login(email, password)`, `fun register(displayName, email, password)`, `fun resetPassword(email)`
  - `val isLoggedIn: Boolean` (= `currentUserId != null`)
- Nav graph:
  - `startDestination="@id/authFragment"`
  - `authFragment` eklenir, label "GeoNote", action `authToNotes`, `popUpTo="@id/nav_graph"`, `popUpToInclusive="true"`.
- `AuthFragment`:
  - Açılışta `isLoggedIn` ise hemen `authToNotes`.
  - `fragment_auth.xml`: `TabLayout` (Giriş / Kayıt), `inputDisplayName` (yalnız Kayıt'ta görünür), `inputEmail`, `inputPassword`, `btnSubmit`, `txtForgotPassword`, `progressAuth`.

- [ ] **Adım 1: Başarısız testleri yaz**
  - `login_blankEmail_showsError`: mesaj "E-posta boş olamaz."
  - `register_shortName_showsError`: 1 karakter → "Görünen ad 2-30 karakter olmalı."
  - `register_longName_showsError`: 31 karakter → aynı mesaj.
  - `login_success_emitsLoggedIn`
  - `login_failure_emitsRepositoryMessage`: fake `Result.failure(Exception("E-posta veya şifre hatalı."))` → `Error` aynı metinle.
  - `resetPassword_success_emitsMessage`: "Şifre sıfırlama bağlantısı e-postana gönderildi."
  - `register_success_emitsLoggedIn`: fake, kayıtta verilen adı saklar.
  - `login_withoutProfile_emitsNeedsProfile`, ardından `completeProfile("Ayşe")` → `LoggedIn`.
- [ ] **Adım 2:** FAIL.
- [ ] **Adım 3:** Uygula. Doğrulama kuralları ViewModel'de (boşluklar `trim`'lenir); Firebase hataları repository'den gelir.
- [ ] **Adım 4:** PASS + `assembleDebug`. Emülatörde açılış giriş ekranı olmalı.
- [ ] **Adım 5:** Commit: `feat: giriş ve kayıt ekranı`.

### Task 5 (Görev 5): Sahipliğe duyarlı senkronizasyon

**Dosyalar:**
- Değiştir: `data/repository/GeoNoteRepository.kt` + `Impl`, `data/datasource/remote/RemoteDataSource.kt` + `Impl`
- Test: `app/src/test/java/com/example/geonote/data/repository/GeoNoteRepositoryImplTest.kt` (+ `FakeLocalDataSource`, `FakeRemoteDataSource`)

**Arayüzler:**
- `GeoNoteRepositoryImpl` constructor'ına `authRepository: AuthRepository` eklenir.
- `RemoteDataSource`:
  - `addNoteToFireBase(note)` artık `document(id).set(note.toOwnerWriteMap(), SetOptions.merge())` yapar.
  - Yeni: `suspend fun getMyNotes(ownerId: String): List<NoteNetwork>` (`whereEqualTo("ownerId", ownerId)`).
  - Eski `getAllNotesFromFireBase` arayüzde kalır ama repository artık onu çağırmaz.
- `GeoNoteRepository`'ye eklenir:
  - `suspend fun onLoggedIn()`: `claimOrphanNotes(uid)` → `syncUsyncedNotes()`
  - `suspend fun unsyncedCount(): Int`
  - `suspend fun signOut()`: `deleteAllNotes()` → `authRepository.signOut()`
- Davranış değişiklikleri:
  - `insertNote(note)`: `ownerId = currentUserId` ve `isSynced = false` olarak kaydeder.
  - `getAllNotes()`: `getNotesByOwner(currentUserId ?: "")` döner.
  - `syncUsyncedNotes()`: kullanıcı yoksa hiçbir şey yapmaz. Yalnız kendi notlarını, `myDisplayName()` adıyla yükler. Ad `null` ise yükleme atlanır (spec §8: önce profil). `downloadMissingNotes()` ise `getMyNotes(uid)` kullanır.

- [ ] **Adım 1: Başarısız testleri yaz**
  - `insertNote_stampsCurrentOwner`
  - `sync_uploadsWithOwnerName`: fake remote'a giden `ownerName == "Ayşe"`, `visibility` doğru.
  - `sync_withoutProfileName_uploadsNothing`
  - `sync_notLoggedIn_doesNothing`
  - `editingNote_resetsSyncAndSendsNewVisibility`: herkese açık bir not `isPublic = false` ile yeniden kaydedilir → yerelde `isSynced` false, remote'a `visibility "private"` gider.
  - `download_onlyRequestsMyNotes`: fake remote `getMyNotes`'un `"u1"` ile çağrıldığını kaydeder, `getAllNotesFromFireBase` hiç çağrılmaz.
  - `onLoggedIn_claimsOrphansThenUploads`
  - `signOut_clearsLocalNotes`: sonra `getAllNotes()` boş liste yayar ve `authRepository.signOut` çağrılmıştır.
- [ ] **Adım 2:** FAIL. **Adım 3:** Uygula. **Adım 4:** PASS + `assembleDebug`.
- [ ] **Adım 5:** `AuthFragment` başarılı girişten sonra (ve açılışta oturum varsa) `AuthViewModel` üzerinden `geoNoteRepository.onLoggedIn()` tetikler. Bu iş `AuthViewModel`'e ikinci bağımlılık olarak eklenir; Görev 4 testleri bir fake ile güncellenir.
- [ ] **Adım 6:** Commit: `feat: sahipliğe duyarlı senkronizasyon`.

### Task 6 (Görev 6): Günlüğüm'de görünürlük seçimi

**Dosyalar:**
- Değiştir:
  - `ui/notes/NoteViewModel.kt`
  - `ui/notes/NoteDetailFragment.kt`
  - `res/layout/fragment_note_detail.xml`: `txtNoteLocation` altına `SwitchMaterial` id `switchPublic`, metin "Herkese açık"; altında küçük `txtPublicHint`.
  - `res/layout/item_note.xml`: başlığın sağına `imgVisibility`. `isPublic` ise `ic_public`, değilse `ic_lock` (vector asset olarak eklenir).
  - `nav_graph.xml`: `notesFragment` label → "Günlüğüm".
- Test: `app/src/test/java/com/example/geonote/ui/notes/NoteViewModelTest.kt`

**Arayüzler:**
- `NoteViewModel` constructor'ına `authRepository: AuthRepository` eklenir.
- `saveNote(...)` imzasına `isPublic: Boolean = false` eklenir; mevcut parametreler korunur.
- Yeni `val saveError: SharedFlow<String>`. Fragment bunu toast ile gösterir ve hata varsa ekranı **kapatmaz**. Bu yüzden `saveNote` artık `Boolean` döndürür; `true` ise fragment `popBackStack` yapar.
- Kurallar:
  - Herkese açık + `!isEmailVerified` → `false` döner, hata "Herkese açık paylaşmak için önce e-postanı doğrula (Profil sekmesi)."
  - Herkese açık + `latitude == 0.0 && longitude == 0.0` → `false`, hata "Konumu olmayan bir not herkese açık paylaşılamaz."
- Düzenleme modunda `switchPublic` kayıtlı notun `isPublic` değeriyle dolar.

- [ ] **Adım 1: Başarısız testleri yaz:** `privateSave_succeeds`, `publicUnverified_isRejected`, `publicWithoutLocation_isRejected`, `publicVerifiedWithLocation_savesIsPublicTrue`.
- [ ] **Adım 2–4:** FAIL → uygula → PASS + `assembleDebug`.
- [ ] **Adım 5:** Commit: `feat: not görünürlük seçimi`.

### Task 7 (Görev 7): Alt menü ve kendi profilim

**Dosyalar:**
- Oluştur:
  - `res/menu/bottom_nav.xml`: `notesFragment` "Günlüğüm", `discoverFragment` "Keşfet", `profileFragment` "Profil". Öğe id'leri hedef id'leriyle aynı olmalı.
  - `ui/profile/ProfileFragment.kt`, `ui/profile/ProfileViewModel.kt`, `ui/profile/ProfileState.kt`, `res/layout/fragment_profile.xml`
  - `ui/discover/DiscoverFragment.kt`: Görev 9'a kadar "Yakında" yazan boş ekran.
- Değiştir:
  - `res/layout/activity_main.xml`: `BottomNavigationView` id `bottomNav`, ekranın altına; `nav_host_fragment` alt kısmı ona bağlanır.
  - `MainActivity.kt`: `bottomNav.setupWithNavController`. `AppBarConfiguration` üst düzey ekranları (notes, discover, profile) içerir, böylece onlarda geri oku görünmez. `bottomNav` yalnız bu üç ekranda görünür.
  - `nav_graph.xml`: `discoverFragment`, `profileFragment` (argüman `userId: string`, varsayılan `""`). `profileToPublicNote` action'ı Görev 10'da eklenir.
- Test: `app/src/test/java/com/example/geonote/ui/profile/ProfileViewModelTest.kt`

**Arayüzler:**
- `ProfileViewModel @Inject constructor(authRepository: AuthRepository, geoNoteRepository: GeoNoteRepository)`. Anı listesi ve `DiscoverRepository` bağımlılığı Görev 10'da eklenir.
- `sealed class ProfileState { Loading; Loaded(val profile: UserProfile, val isMe: Boolean, val isVerified: Boolean); Error(val message: String) }`. Görev 10, `Loaded`'a `val publicNotes: List<PublicNote> = emptyList()` ekler.
- Olaylar:
  - `fun resendVerification()`
  - `fun refreshVerification()`
  - `fun requestSignOut()`: gönderilmemiş not varsa `signOutWarning: SharedFlow<Int>` ile sayıyı yayar. Fragment onay penceresi gösterir: "N not henüz buluta gönderilmedi. Çıkış yaparsan bu notlar kaybolacak."
  - `fun confirmSignOut()`: `geoNoteRepository.signOut()`, ardından `signedOut` olayı → `R.id.authFragment`'e gidilir (back stack temizlenir).

- [ ] **Adım 1: Başarısız testleri yaz:** `ownProfile_showsVerificationState`, `requestSignOut_withUnsynced_emitsWarningCount`, `requestSignOut_allSynced_signsOutDirectly`, `refreshVerification_updatesState`.
- [ ] **Adım 2–4:** FAIL → uygula → PASS + `assembleDebug`. Emülatörde üç sekme arasında geçiş yapılabilmeli; giriş ve detay ekranlarında alt menü gizli olmalı.
- [ ] **Adım 5:** Commit: `feat: alt menü ve profil`.

### Task 8 (Görev 8): Keşfet veri katmanı

**Dosyalar:**
- Oluştur: `data/model/PublicNote.kt`, `data/repository/DiscoverRepository.kt` + `Impl`, `data/repository/NoteSorting.kt`
- Değiştir: `di/BindingModule.kt`
- Test: `app/src/test/java/com/example/geonote/data/repository/NoteSortingTest.kt`

**Arayüzler:**
- `data class PublicNote(val id, title, description: String, val latitude, longitude: Double, val timestamp: Long, val ownerId, ownerName: String, val helpfulCount: Long)` + `fun NoteNetwork.toPublicNote()`
- `enum class SortMode { NEAREST, MOST_HELPFUL }`
- `fun sortPublicNotes(notes: List<PublicNote>, centerLat: Double, centerLng: Double, mode: SortMode): List<PublicNote>`. Uzaklık `GeoFireUtils.getDistanceBetween` ile hesaplanır. `MOST_HELPFUL`'da eşitlik olursa yakın olan önce gelir.
- `interface DiscoverRepository`:
  - `suspend fun notesInArea(centerLat: Double, centerLng: Double, radiusMeters: Double): Result<List<PublicNote>>`:
    - `GeoFireUtils.getGeoHashBounds` ile sınırlar hesaplanır.
    - Her sınır için `whereEqualTo("visibility","public").orderBy("geohash").startAt(b.startHash).endAt(b.endHash).limit(50)` sorgusu atılır.
    - Sonuçlar birleştirilir, `id` tekrarları ayıklanır, yarıçap dışındakiler (geohash'in yanlış pozitifleri) atılır, toplam 50'ye kırpılır.
  - `suspend fun userPublicNotes(uid: String): Result<List<PublicNote>>`: `whereEqualTo("ownerId",uid).whereEqualTo("visibility","public").orderBy("timestamp", DESC)`
  - `suspend fun getNote(id: String): Result<PublicNote>`
  - `suspend fun isHelpfulByMe(noteId: String): Boolean`
  - `suspend fun setHelpful(noteId: String, helpful: Boolean): Result<Unit>`: tek `WriteBatch` içinde `helpful/{uid}` set/delete + `helpfulCount` `FieldValue.increment(±1)`.
  - `suspend fun report(noteId: String, reason: String): Result<Unit>`
- Önemli: Firestore'un "index gerekiyor" hatası logcat'e `Log.e("DiscoverIndex", e.message)` ile tam yazılır. Mesajdaki konsol bağlantısı Görev 11'de kullanılacak.

- [ ] **Adım 1: Başarısız testleri yaz**
  - `nearest_ordersByDistanceFromCenter`: merkez Galata (41.0256, 28.9742); Karaköy (41.0221, 28.9770) Kadıköy'den (40.9909, 29.0303) önce gelir.
  - `mostHelpful_ordersByCountThenDistance`
  - `emptyList_staysEmpty`
- [ ] **Adım 2–4:** FAIL → uygula → PASS + `assembleDebug`.
- [ ] **Adım 5:** Commit: `feat: keşfet veri katmanı`.

### Task 9 (Görev 9): Keşfet ekranı

**Dosyalar:**
- Değiştir: `ui/discover/DiscoverFragment.kt`
- Oluştur: `ui/discover/DiscoverViewModel.kt`, `ui/discover/DiscoverState.kt`, `ui/discover/PublicNotesAdapter.kt`, `res/layout/fragment_discover.xml`, `res/layout/item_public_note.xml`
- Test: `app/src/test/java/com/example/geonote/ui/discover/DiscoverViewModelTest.kt`

**Arayüzler:**
- `sealed class DiscoverState { Idle; Loading; Loaded(val notes: List<PublicNote>, val mode: SortMode); Empty; Error(val message: String) }`
- `DiscoverViewModel`:
  - `fun onAreaChanged(centerLat: Double, centerLng: Double, radiusMeters: Double)`: önceki istek iptal edilir (`Job.cancel`).
  - `fun setSortMode(mode: SortMode)`: yeniden ağ isteği yapmadan, son sonuçları yeniden sıralar.
- `fragment_discover.xml`:
  - Üst %45'te `SupportMapFragment` id `discoverMap`.
  - Altta `ChipGroup` (`chipNearest` "Yakın", `chipHelpful` "En faydalı"), `RecyclerView` id `discoverList`, `txtDiscoverEmpty`, `progressDiscover`.
- Harita davranışı:
  - Açılışta konum izni varsa `FusedLocationProviderClient.lastLocation`'a, yoksa İstanbul'a (41.0082, 28.9784, zoom 12) gider.
  - `setOnCameraIdleListener` içinde yarıçap = `VisibleRegion` köşegeninin yarısı, en fazla 50 km.
  - Pinin bilgi penceresine veya satıra dokununca `discoverToPublicNote(noteId)` (Görev 10).
- `item_public_note.xml`: başlık, açıklamanın ilk 2 satırı, "👤 {ownerName} · {göreli tarih}", "👍 {helpfulCount}".

- [ ] **Adım 1: Başarısız testleri yaz**
  - `area_loaded_sortedNearestByDefault`
  - `area_emptyResult_emitsEmpty`
  - `areaError_showsOfflineMessage`: hata → `Error("Keşfet için internet gerekiyor.")`
  - `setSortMode_resortsWithoutRefetch`: fake çağrı sayısı 1 kalır.
- [ ] **Adım 2–4:** FAIL → uygula → PASS + `assembleDebug`.
- [ ] **Adım 5:** Commit: `feat: keşfet ekranı`.

### Task 10 (Görev 10): Anı detayı, faydalı, şikayet ve başkasının profili

**Dosyalar:**
- Oluştur: `ui/discover/PublicNoteFragment.kt`, `ui/discover/PublicNoteViewModel.kt`, `ui/discover/PublicNoteState.kt`, `res/layout/fragment_public_note.xml`, `res/menu/menu_public_note.xml` ("Şikayet et")
- Değiştir:
  - `nav_graph.xml`: `publicNoteFragment` (argüman `noteId: string`), action'lar `discoverToPublicNote`, `publicNoteToProfile(userId)`, `profileToPublicNote(noteId)`.
  - `ui/profile/ProfileViewModel.kt` + Fragment: `DiscoverRepository` eklenir; `userId` boşsa kendi profilim, değilse o kullanıcı. Listede `userPublicNotes`. Başkasının profilinde çıkış/doğrulama bölümleri gizlenir.
- Test: `app/src/test/java/com/example/geonote/ui/discover/PublicNoteViewModelTest.kt`, `ProfileViewModelTest`'e ek testler.

**Arayüzler:**
- `sealed class PublicNoteState { Loading; Loaded(val note: PublicNote, val isMine: Boolean, val helpfulByMe: Boolean, val canInteract: Boolean); Error(val message: String) }`. `canInteract = isEmailVerified && !isMine`.
- `PublicNoteViewModel`:
  - `fun toggleHelpful()`: arayüz hemen güncellenir (sayaç ±1). Hata olursa geri alınır ve mesaj gösterilir. İstek sürerken gelen dokunuşlar yok sayılır.
  - `fun report(reason: String)`: başarıda mesaj "Şikayetin alındı, teşekkürler."
  - Doğrulanmamış kullanıcı düğmeye basarsa: "Bunun için önce e-postanı doğrula (Profil sekmesi)."
- Şikayet penceresi seçenekleri: "Uygunsuz içerik", "Yanlış konum", "Spam", "Diğer".
- Kendi notunda "Faydalı buldum" düğmesi gizlenir.

- [ ] **Adım 1: Başarısız testleri yaz**
  - `ownNote_cannotInteract`
  - `unverified_cannotInteract_andShowsMessageOnTap`
  - `toggleHelpful_optimisticIncrement`
  - `toggleHelpful_failure_rollsBack`
  - `toggleHelpful_ignoresTapWhileInFlight`
  - `report_success_showsThanks`
  - `otherProfile_loadsPublicNotes_hidesAccountActions`
- [ ] **Adım 2–4:** FAIL → uygula → PASS + `assembleDebug`.
- [ ] **Adım 5:** Commit: `feat: anı detayı, faydalı ve şikayet`.

### Task 11 (Görev 11): Firebase kurulumu ve uçtan uca doğrulama

Bu görev kullanıcıyla **birlikte, adım adım** yapılır. Konsol adımlarını kullanıcı uygular; her adım ona ayrıntılı anlatılır.

- [ ] **Adım 1:** Konsol → Authentication → Sign-in method → **Email/Password** etkinleştirilir.
- [ ] **Adım 2:** Konsol → Firestore → `notes` koleksiyonu silinir. Bu sırayla yapılmalı: yeni kurallar yayınlanmadan önce, sahibi olmayan eski belgeler kaldırılır (spec §8).
- [ ] **Adım 3:** Yeni sürüm emülatöre kurulur. Kullanıcı kendi hesabını açar (kendi e-postasıyla, şifreyi kendisi yazar). Eski 3 notun Günlüğüm'de durduğu ve `isSynced = 1` olduğu `run-as sqlite3` ile kontrol edilir.
- [ ] **Adım 4:** Spec §10'daki kurallar Firestore → Rules'a yapıştırılır ve **Publish** edilir.
- [ ] **Adım 5:** Keşfet ve profil ekranları açılır. Logcat'teki `DiscoverIndex` bağlantılarından iki bileşik indeks oluşturulur (`visibility+geohash`, `ownerId+visibility+timestamp DESC`). İndekslerin "Enabled" olması beklenir.
- [ ] **Adım 6:** Authentication → Sign-in method → **Anonymous** kapatılır.
- [ ] **Adım 7:** Spec §12 senaryoları ikinci bir test hesabıyla oynanır. Test hesabı kullanıcının onayıyla ve kullanıcının seçtiği bir e-postayla açılır. Her senaryonun sonucu tabloya yazılır:
  - Gizli not B'de görünmüyor.
  - Açık → gizli değişikliği yansıyor.
  - Faydalı +1 / −1; kendi notuna basılamıyor.
  - Doğrulanmamış hesap paylaşamıyor; "Doğruladım, yenile"den hemen sonra paylaşabiliyor.
  - İnternetsiz not, bağlantı gelince yükleniyor.
  - Çıkış → B girişi: A'nın notları görünmüyor.
  - Keşfet internetsizken mesaj gösteriyor.
- [ ] **Adım 8:** Bütün birim testleri + `connectedDebugAndroidTest` + `assembleDebug` son kez çalıştırılır.
- [ ] **Adım 9:** Commit: `chore: sosyal GeoNote tamamlandı`.
