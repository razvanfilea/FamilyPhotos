package net.theluckycoder.familyphotos.core.data.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.theluckycoder.familyphotos.core.data.local.db.FavoritePhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.LocalFolderBackupDao
import net.theluckycoder.familyphotos.core.data.local.db.LocalPhotoHashDao
import net.theluckycoder.familyphotos.core.data.local.db.LocalPhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.NetworkFoldersDao
import net.theluckycoder.familyphotos.core.data.local.db.NetworkPhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.PhotosDatabase
import net.theluckycoder.familyphotos.core.data.local.db.UploadQueueDao

@InstallIn(SingletonComponent::class)
@Module
internal class DatabaseModule {

    @Provides
    fun provideAppDatabase(@ApplicationContext context: Context): PhotosDatabase =
        PhotosDatabase.getDatabase(context)

    @Provides
    fun provideLocalPhotosDao(photosDatabase: PhotosDatabase): LocalPhotosDao =
        photosDatabase.localPhotosDao()

    @Provides
    fun provideNetworkPhotosDao(photosDatabase: PhotosDatabase): NetworkPhotosDao =
        photosDatabase.networkPhotosDao()

    @Provides
    fun provideLocalFolderBackupDao(photosDatabase: PhotosDatabase): LocalFolderBackupDao =
        photosDatabase.localFolderBackupDao()

    @Provides
    fun provideFavoritesPhotosDao(photosDatabase: PhotosDatabase): FavoritePhotosDao =
        photosDatabase.favoritePhotosDao()

    @Provides
    fun provideUploadQueueDao(photosDatabase: PhotosDatabase): UploadQueueDao =
        photosDatabase.uploadQueueDao()

    @Provides
    fun provideNetworkFoldersDao(photosDatabase: PhotosDatabase): NetworkFoldersDao =
        photosDatabase.networkFoldersDao()

    @Provides
    fun provideLocalPhotoHashDao(photosDatabase: PhotosDatabase): LocalPhotoHashDao =
        photosDatabase.localPhotoHashDao()
}
