package com.myurrrjj.chronicle.di

import android.content.Context
import com.myurrrjj.chronicle.core.ml.MlKitFaceDetector
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MlModule {

    @Provides
    @Singleton
    fun provideMlKitFaceDetector(): MlKitFaceDetector {
        return MlKitFaceDetector()
    }

    @Provides
    @Singleton
    fun provideSemanticMeanFile(@ApplicationContext context: Context): File {
        return File(context.filesDir, "semantic_mean.bin")
    }
}