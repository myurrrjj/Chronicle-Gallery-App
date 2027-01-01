package com.myurrrjj.chronicle.di

import com.myurrrjj.chronicle.data.repository.IndexingHistoryRepositoryImpl
import com.myurrrjj.chronicle.domain.repository.IndexingHistoryRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class IndexingModule {

    @Binds
    @Singleton
    abstract fun bindIndexingHistoryRepository(
        impl: IndexingHistoryRepositoryImpl
    ): IndexingHistoryRepository
}