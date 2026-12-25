package com.myurrrjj.chronicle.di

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.myurrrjj.chronicle.core.util.NativeThumbnailFetcher
import com.myurrrjj.chronicle.core.util.RawThumbnailFetcher
import com.myurrrjj.chronicle.core.util.RawThumbnailStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CoilModule {

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        rawThumbnailStore: RawThumbnailStore
    ): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(RawThumbnailFetcher.Factory(rawThumbnailStore))
                add(NativeThumbnailFetcher.Factory(context, rawThumbnailStore))
            }
            .memoryCache {
                MemoryCache.Builder(context)
                    .maxSizePercent(.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(
                        context.cacheDir.resolve("gallery_image_cache")
                    )
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }
}