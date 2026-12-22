package com.example.geonote

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.graphics.drawable.DrawerArrowDrawable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.navOptions
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupActionBarWithNavController
import com.example.geonote.ui.common.MagicBottomBar
import com.example.geonote.ui.common.isNightMode
import com.example.geonote.ui.onboarding.OnboardingViewModel
import com.example.geonote.ui.common.setupWithNavController
import com.google.android.material.appbar.MaterialToolbar
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var navController: NavController
    private val onboarding: OnboardingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Açılış ekranı: super.onCreate'ten önce kurulmalı; sonra Theme.GeoNote'a geçilir
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        val bottomNav = findViewById<MagicBottomBar>(R.id.bottomNav)
        val navHost = findViewById<View>(R.id.nav_host_fragment)
        val backdrop = findViewById<View>(R.id.statusBackdrop)
        // Kök yalnız üst/yan boşluğu bırakır; alt boşluğu (gezinme çubuğu) alt menü kendi
        // içine alır, menü yokken de ekran alanı alt boşluk alır
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(systemBars.left, 0, systemBars.right, 0)
            backdrop.updateLayoutParams { height = systemBars.top }
            navBarInset = systemBars.bottom
            imeInset = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            applyBottomInset(bottomNav, navHost)
            insets
        }

        // Toolbar'ı ActionBar yapıyoruz ki fragmentların menüleri (Haritada Göster) görünsün
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))

        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHostFragment.navController
        // Grafik kodda kurulur: çıkış yapmış yeni kullanıcı tanıtımla başlar (ekran dönünce yığın korunur)
        val graph = navController.navInflater.inflate(R.navigation.nav_graph)
        if (onboarding.shouldShow()) graph.setStartDestination(R.id.onboardingFragment)
        navController.graph = graph

        // Başlık ve geri oku navigation graph'a göre otomatik güncellenir
        // Giriş ve alt menü ekranları üst düzey sayılır: geri oku çıkmaz
        val topLevel = setOf(
            R.id.onboardingFragment, R.id.authFragment, R.id.notesFragment, R.id.discoverFragment, R.id.profileFragment
        )
        setupActionBarWithNavController(navController, AppBarConfiguration(topLevel))

        // Alt menü yalnız üç sekme ekranında görünür (giriş ve detay ekranlarında gizli)
        bottomNav.inflateMenu(R.menu.bottom_nav)
        bottomNav.setupWithNavController(navController)
        // Alt boşluğu kendimiz yönettiğimiz için menünün kendi inset işlemesini kapat
        ViewCompat.setOnApplyWindowInsetsListener(bottomNav) { _, insets -> insets }
        // Sekme geçişlerinde geri yığını büyümesin, sekme durumu saklanıp geri yüklensin
        bottomNav.setOnItemSelectedListener { itemId ->
            navController.navigate(itemId, null, navOptions {
                launchSingleTop = true
                restoreState = true
                popUpTo(R.id.notesFragment) { saveState = true }
            })
            true
        }
        bottomNav.setOnItemReselectedListener { }
        navController.addOnDestinationChangedListener { _, destination, _ ->
            onTabDestination = destination.id in BOTTOM_NAV_DESTINATIONS
            applyBottomInset(bottomNav, navHost)
            applyToolbarStyle(destination.id)
        }
    }

    private var navBarInset = 0
    private var imeInset = 0
    private var imeVisible = false
    private var onTabDestination = false

    // Kenardan kenara düzende pencere klavye için kendiliğinden küçülmez: klavye görünürken içerik
    // alanının altına klavye yüksekliği kadar boşluk veririz (araç çubuğu yerinde kalır, içerik klavyenin
    // üstünde biter). Klavye açıkken alt menü gizlenir; yoksa klavyenin altında kalıp boşluğu şişirirdi.
    private fun applyBottomInset(bottomNav: MagicBottomBar, navHost: View) {
        bottomNav.isVisible = onTabDestination && !imeVisible
        when {
            imeVisible -> {
                navHost.setPadding(0, 0, 0, imeInset)
            }
            bottomNav.isVisible -> {
                bottomNav.setPadding(0, 0, 0, navBarInset)
                navHost.setPadding(0, 0, 0, 0)
            }
            else -> navHost.setPadding(0, 0, 0, navBarInset)
        }
    }

    // Sekme ve giriş ekranlarında üst çubuk yok (sayfa kendi başlığını çizer). Detay ekranlarında
    // yalnız geri oku kalır: başlıksız, düz zeminli; kahraman ekranlarında zemin kahramanın üst rengi
    private fun applyToolbarStyle(destinationId: Int) {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        val root = findViewById<View>(R.id.main)
        val hero = destinationId in HERO_DESTINATIONS
        toolbar.isVisible = destinationId !in BOTTOM_NAV_DESTINATIONS &&
            destinationId != R.id.authFragment && destinationId != R.id.mapFragment &&
            destinationId != R.id.onboardingFragment
        supportActionBar?.setDisplayShowTitleEnabled(false)
        val background = getColor(if (hero) R.color.okyanus_koyu else R.color.kum)
        val foreground = getColor(if (hero) R.color.white else R.color.murekkep)
        // Sürükleyici ekranlarda (anı sayfası) içerik ekranın en üstünden başlar: gökyüzü sahnesi
        // durum çubuğunun ve şeffaf araç çubuğunun altına uzanır, geri oku sahnenin üstünde kalır
        val immersive = destinationId in IMMERSIVE_DESTINATIONS
        val navHost = findViewById<View>(R.id.nav_host_fragment)
        navHost.updateLayoutParams<androidx.constraintlayout.widget.ConstraintLayout.LayoutParams> {
            if (immersive) {
                topToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
                topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            } else {
                topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
                topToBottom = R.id.toolbar
            }
        }
        toolbar.translationZ = if (immersive) 8f else 0f
        findViewById<View>(R.id.statusBackdrop).translationZ = if (immersive) 8f else 0f
        toolbar.setBackgroundColor(if (immersive) android.graphics.Color.TRANSPARENT else background)
        // Geri oku NavigationUI tarafından hedef değişiminden sonra da güncellenebildiği için
        // renk hem şimdi hem düzen tamamlandıktan sonra uygulanır
        val tintIcons = Runnable {
            toolbar.setNavigationIconTint(foreground)
            // NavigationUI geri okunu DrawerArrowDrawable olarak koyar; rengini doğrudan ver
            (toolbar.navigationIcon as? DrawerArrowDrawable)?.color = foreground
            toolbar.overflowIcon?.setTint(foreground)
        }
        tintIcons.run()
        toolbar.post(tintIcons)
        // Kahramanın durum çubuğu arkasına da uzanması için durum çubuğu zemini aynı renk olur
        findViewById<View>(R.id.statusBackdrop)
            .setBackgroundColor(if (immersive) android.graphics.Color.TRANSPARENT else background)
        WindowCompat.getInsetsController(window, root).isAppearanceLightStatusBars = !hero && !isNightMode
    }

    private companion object {
        val BOTTOM_NAV_DESTINATIONS =
            setOf(R.id.notesFragment, R.id.discoverFragment, R.id.profileFragment)
        // Üstü gradyan kahraman olan ekranlar (kendi profilim, başkasının profili, herkese açık anı)
        val IMMERSIVE_DESTINATIONS = setOf(R.id.publicNoteFragment)
        val HERO_DESTINATIONS =
            setOf(R.id.publicNoteFragment, R.id.userProfileFragment, R.id.profileFragment)
    }

    override fun onSupportNavigateUp(): Boolean {
        // Üstteki geri okunu da geri tuşu gibi işle: böylece ekranların geri tuşu kontrolleri
        // (örn. not detayındaki "Değişiklikler kaydedilsin mi?" sorusu) ok için de çalışır
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
