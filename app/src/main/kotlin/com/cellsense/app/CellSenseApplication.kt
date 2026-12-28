package com.cellsense.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.cellsense.core.common.di.ApplicationScope
import com.cellsense.core.data.worker.DataRetentionWorker
import com.cellsense.feature.widget.coordinator.WidgetUpdateCoordinator
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class CellSenseApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var widgetUpdateCoordinator: WidgetUpdateCoordinator

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        DataRetentionWorker.schedule(this)
        applicationScope.launch {
            widgetUpdateCoordinator.publishGeneratedPreviewsIfDue()
        }
    }
}
