package com.siam.perpradarscanner

import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.telemetry.TelemetryProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.siam.perpradarscanner", appContext.packageName)
    }

    @Test
    fun telemetryProvider_streamsTrajectoriesCsvOverContentResolverPipe() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val eventsFile = File(appContext.filesDir, RuleEventRecorder.FILE_NAME)
        val backupBytes = if (eventsFile.exists()) eventsFile.readBytes() else null

        try {
            val uri = Uri.parse(TelemetryProvider.TRAJECTORIES_URI_STRING)
            assertEquals("text/csv", appContext.contentResolver.getType(uri))

            val csv = appContext.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            }
            assertNotNull(csv)
            val lines = csv!!.trimEnd().lines()
            assertTrue(lines.isNotEmpty())
            assertTrue(lines.first().startsWith("outcomeId,ruleId,ruleName,"))
            assertTrue(lines.first().endsWith(",ruleSnapshotJson,exportSchemaVersion"))
        } finally {
            if (backupBytes != null) {
                eventsFile.writeBytes(backupBytes)
            }
        }
    }

    @Test
    fun telemetryProvider_servesBotArchiveAndEnforcesReadTelemetryPermission() {
        assertNotEquals("23043RP34G", Build.MODEL)
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val botFile = File(appContext.filesDir, PaperBotEngine.FILE_NAME)
        val backupBytes = if (botFile.exists()) botFile.readBytes() else null

        try {
            val uri = Uri.parse(TelemetryProvider.BOT_ARCHIVE_URI_STRING)
            assertEquals("application/json", appContext.contentResolver.getType(uri))

            val payload = appContext.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            }
            assertNotNull(payload)
            assertTrue(payload!!.contains("openPositions"))
            assertTrue(payload.contains("closedPositions"))

            val component = ComponentName(appContext, TelemetryProvider::class.java)
            @Suppress("DEPRECATION")
            val providerInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getProviderInfo(
                    component,
                    PackageManager.ComponentInfoFlags.of(0L)
                )
            } else {
                appContext.packageManager.getProviderInfo(component, 0)
            }
            assertTrue(providerInfo.exported)
            assertEquals(
                "com.siam.perpradarscanner.permission.READ_TELEMETRY",
                providerInfo.readPermission
            )
        } finally {
            if (backupBytes != null) {
                botFile.writeBytes(backupBytes)
            }
        }
    }

    @Test
    fun fileProvider_servesSharedLedgerAndCsvFromCacheExports() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val exportsDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        val ledgerFile = File(exportsDir, "test_paperbot_ledger.jsonl")
        val sampleJsonl = """{"eventId":"evt-1","sequence":1,"epochId":"epoch_1"}"""
        try {
            ledgerFile.writeText(sampleJsonl, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                ledgerFile
            )
            assertTrue(uri.toString().startsWith("content://${appContext.packageName}.fileprovider/"))
            val readBack = appContext.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            }
            assertEquals(sampleJsonl, readBack)
        } finally {
            ledgerFile.delete()
        }
    }
}
