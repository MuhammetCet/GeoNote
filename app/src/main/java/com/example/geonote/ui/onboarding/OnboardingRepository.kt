package com.example.geonote.ui.onboarding

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

// İlk açılış tanıtımının "görüldü" bilgisi
interface OnboardingRepository {
    val isSeen: Boolean
    fun markSeen()
}

class OnboardingRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context
) : OnboardingRepository {

    private val prefs = context.getSharedPreferences("geonote_settings", Context.MODE_PRIVATE)

    override val isSeen: Boolean get() = prefs.getBoolean(KEY, false)

    override fun markSeen() {
        prefs.edit().putBoolean(KEY, true).apply()
    }

    private companion object {
        const val KEY = "onboarding_seen"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class OnboardingModule {
    @Binds
    abstract fun bindOnboardingRepository(impl: OnboardingRepositoryImpl): OnboardingRepository
}
