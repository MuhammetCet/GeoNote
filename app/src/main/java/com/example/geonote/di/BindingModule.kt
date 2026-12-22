package com.example.geonote.di

import com.example.geonote.data.datasource.local.LocalDataSource
import com.example.geonote.data.datasource.local.LocalDataSourceImpl
import com.example.geonote.data.datasource.remote.RemoteDataSource
import com.example.geonote.data.datasource.remote.RemoteDataSourceImpl
import com.example.geonote.data.repository.AuthRepository
import com.example.geonote.data.repository.AuthRepositoryImpl
import com.example.geonote.data.repository.DiscoverRepository
import com.example.geonote.data.repository.DiscoverRepositoryImpl
import com.example.geonote.data.repository.GeoNoteRepository
import com.example.geonote.data.repository.GeoNoteRepositoryImpl
import com.example.geonote.data.repository.AndroidPhotoEncoder
import com.example.geonote.data.repository.GeocoderPlaceNameRepository
import com.example.geonote.data.repository.PhotoEncoder
import com.example.geonote.data.repository.PlaceNameRepository
import com.example.geonote.data.repository.MapSettingsRepository
import com.example.geonote.data.repository.MapSettingsRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
abstract class BindingModule {

    @Singleton
    @Binds
    abstract fun bindLocalDataSource (localDataSourceImpl: LocalDataSourceImpl) : LocalDataSource

    @Singleton
    @Binds
    abstract fun bindRemoteDataSource(remoteDataSourceImpl: RemoteDataSourceImpl) : RemoteDataSource

    @Singleton
    @Binds
    abstract fun bindGeoNoteRepository(geoNoteRepositoryImpl: GeoNoteRepositoryImpl) : GeoNoteRepository

    @Singleton
    @Binds
    abstract fun bindAuthRepository(authRepositoryImpl: AuthRepositoryImpl) : AuthRepository

    @Singleton
    @Binds
    abstract fun bindDiscoverRepository(discoverRepositoryImpl: DiscoverRepositoryImpl) : DiscoverRepository

    @Singleton
    @Binds
    abstract fun bindPlaceNameRepository(impl: GeocoderPlaceNameRepository) : PlaceNameRepository

    @Singleton
    @Binds
    abstract fun bindPhotoEncoder(impl: AndroidPhotoEncoder) : PhotoEncoder

    @Singleton
    @Binds
    abstract fun bindBlockRepository(impl: com.example.geonote.data.repository.BlockRepositoryImpl) : com.example.geonote.data.repository.BlockRepository

    @Singleton
    @Binds
    abstract fun bindModerationRepository(impl: com.example.geonote.data.repository.ModerationRepositoryImpl) : com.example.geonote.data.repository.ModerationRepository

    @Singleton
    @Binds
    abstract fun bindMapSettings(impl: MapSettingsRepositoryImpl) : MapSettingsRepository

    @Singleton
    @Binds
    abstract fun bindCoverStore(impl: com.example.geonote.data.repository.FileCoverStore) : com.example.geonote.data.repository.CoverStore
}
