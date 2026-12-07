package com.cellsense.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreferencesDataSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `detectedDesignCapacityMah starts null and override takes precedence`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("prefs_test.preferences_pb") },
        )
        val ds = PreferencesDataSource(dataStore)

        val initial = ds.userPreferences.first()
        assertNull(initial.calibration.detectedDesignCapacityMah)
        assertNull(initial.calibration.resolvedDesignCapacityMah)

        ds.setDetectedDesignCapacity(4_500)
        val afterDetect = ds.userPreferences.first()
        assertEquals(4_500, afterDetect.calibration.detectedDesignCapacityMah)
        assertEquals(4_500, afterDetect.calibration.resolvedDesignCapacityMah)

        ds.setDesignCapacityOverride(5_100)
        val afterOverride = ds.userPreferences.first()
        assertEquals(4_500, afterOverride.calibration.detectedDesignCapacityMah)
        assertEquals(5_100, afterOverride.calibration.resolvedDesignCapacityMah)
    }
}
