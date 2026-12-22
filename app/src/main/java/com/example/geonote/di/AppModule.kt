package com.example.geonote.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.geonote.data.local.GeoNoteDao
import com.example.geonote.data.local.GeoNoteDataBase
import com.example.geonote.data.local.MIGRATION_1_2
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import dagger.Binds

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class AppModule {

    @Provides
    @Singleton//db baglantısı
    fun provideGeoNoteDataBase (@ApplicationContext context: Context)  : GeoNoteDataBase{
        return Room.databaseBuilder(context, GeoNoteDataBase::class.java,"geonote_db")
            .addMigrations(MIGRATION_1_2, com.example.geonote.data.local.MIGRATION_2_3,
                com.example.geonote.data.local.MIGRATION_3_4)
            .build()
    }

    @Provides
    @Singleton
    fun provideGeoNoteDao(geoNoteDataBase: GeoNoteDataBase) : GeoNoteDao{//db tamamlandı deo ile iletişim tamam
      return  geoNoteDataBase.getNoteDao()
    }

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth {
        return FirebaseAuth.getInstance()
    }

    @Provides
    @Singleton
    fun provideFusedLocationProviderClient(
        @ApplicationContext context: Context
    ): FusedLocationProviderClient {
        return LocationServices.getFusedLocationProviderClient(context)
    }

}
