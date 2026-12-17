package com.siam.perpradarscanner

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.telemetry.TelemetryProvider
import org.junit.Assert.assertEquals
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
}
