package com.cellsense.feature.widget.di

import com.cellsense.core.domain.repository.WidgetRefresher
import com.cellsense.feature.widget.coordinator.WidgetUpdateCoordinator
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class WidgetModule {

    @Binds
    @Singleton
    abstract fun bindWidgetRefresher(
        impl: WidgetUpdateCoordinator,
    ): WidgetRefresher
}
