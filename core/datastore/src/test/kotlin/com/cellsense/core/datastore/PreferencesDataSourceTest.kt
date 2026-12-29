package com.cellsense.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Locale

class PreferencesDataSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `userPreferences recovers to defaults when DataStore file is corrupted and cycles seed is idempotent`() = runTest {
        val corruptedFile = tempFolder.newFile("corrupted_prefs.preferences_pb")
        corruptedFile.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x7F, 0x11))

        val dataStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
            corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler {
                androidx.datastore.preferences.core.emptyPreferences()
            },
            scope = backgroundScope,
            produceFile = { corruptedFile },
        )
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val ds = PreferencesDataSource(dataStore)
            val recovered = ds.userPreferences.first()
            assertEquals(com.cellsense.core.model.AppLanguage.ENGLISH, recovered.language)

            ds.seedAccumulatedChargedMahIfNeeded(3_000.0)
            ds.seedAccumulatedChargedMahIfNeeded(9_999.0)
            ds.addChargedMah(1_500.0)
            assertEquals(4_500.0, ds.accumulatedChargedMah.first(), 0.01)
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun `userPreferences defaults language from system locale when unset`() = runTest {
        val previousLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("id-ID"))
            val idDataStore = PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("locale_id.preferences_pb") },
            )
            assertEquals(
                com.cellsense.core.model.AppLanguage.INDONESIAN,
                PreferencesDataSource(idDataStore).userPreferences.first().language,
            )

            Locale.setDefault(Locale.forLanguageTag("in-ID"))
            val inDataStore = PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("locale_in.preferences_pb") },
            )
            assertEquals(
                com.cellsense.core.model.AppLanguage.INDONESIAN,
                PreferencesDataSource(inDataStore).userPreferences.first().language,
            )

            Locale.setDefault(Locale.US)
            val enDataStore = PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("locale_en.preferences_pb") },
            )
            assertEquals(
                com.cellsense.core.model.AppLanguage.ENGLISH,
                PreferencesDataSource(enDataStore).userPreferences.first().language,
            )
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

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

    @Test
    fun `hasRequestedNotificationPermission flips from false to true once marked`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("notif_perm.preferences_pb") },
        )
        val ds = PreferencesDataSource(dataStore)
        assertFalse(ds.hasRequestedNotificationPermission.first())
        ds.markNotificationPermissionRequested()
        assertTrue(ds.hasRequestedNotificationPermission.first())
    }

    @Test
    fun `battery optimization alert dismiss flag toggles cleanly`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("battery_opt_alert.preferences_pb") },
        )
        val ds = PreferencesDataSource(dataStore)
        assertFalse(ds.hasDismissedBatteryOptimizationAlert.first())
        ds.setBatteryOptimizationAlertDismissed(true)
        assertTrue(ds.hasDismissedBatteryOptimizationAlert.first())
        ds.setBatteryOptimizationAlertDismissed(false)
        assertFalse(ds.hasDismissedBatteryOptimizationAlert.first())
    }
}
