package com.netscope.watcher.data.repository

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.domain.model.UpdateInfo
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UpdateRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var repository: UpdateRepositoryImpl
    private lateinit var updatesDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        repository = UpdateRepositoryImpl(context)
        updatesDir = File(context.filesDir, "updates").apply { mkdirs() }
    }

    @Test
    fun `downloadApk reuses a previously saved valid APK without network`() = runTest {
        val saved = writeApk("NetScope-1.14.5.apk", VALID_APK_SIZE)

        val info = UpdateInfo(
            versionName = "1.14.5",
            downloadUrl = "",
            releaseUrl = "",
            notes = "",
            apkSizeBytes = VALID_APK_SIZE
        )
        val result = repository.downloadApk(info)

        assertEquals(saved.absolutePath, result.absolutePath)
        assertTrue(saved.exists())
    }

    @Test
    fun `findLatestDownloadedApk selects highest valid version and ignores corrupt files`() = runTest {
        writeApk("NetScope-1.14.5.apk", VALID_APK_SIZE)
        val newest = writeApk("NetScope-1.14.10.apk", VALID_APK_SIZE + 1_000L)
        // Tiny file with a zip header: rejected as too small.
        File(updatesDir, "NetScope-1.15.0.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        }
        // Large file with a bad header: rejected as not an APK.
        File(updatesDir, "NetScope-1.16.0.apk").apply {
            writeBytes(ByteArray(VALID_APK_SIZE.toInt()))
        }

        val latest = repository.findLatestDownloadedApk()

        assertNotNull(latest)
        assertEquals("1.14.10", latest!!.versionName)
        assertEquals(newest.absolutePath, latest.file.absolutePath)
        assertEquals(VALID_APK_SIZE + 1_000L, latest.sizeBytes)
    }

    @Test
    fun `findDownloadedApk verifies expected size and deletes mismatched file`() = runTest {
        val saved = writeApk("NetScope-1.14.5.apk", VALID_APK_SIZE)

        val match = repository.findDownloadedApk("1.14.5", VALID_APK_SIZE)
        assertNotNull(match)
        assertEquals(saved.absolutePath, match!!.absolutePath)

        val mismatch = repository.findDownloadedApk("1.14.5", VALID_APK_SIZE + 5L)
        assertNull(mismatch)
        assertFalse(saved.exists())
        assertNull(repository.findDownloadedApk("1.14.6"))
    }

    private fun writeApk(name: String, size: Long): File {
        val bytes = ByteArray(size.toInt())
        // "PK\x03\x04" zip local file header.
        bytes[0] = 0x50
        bytes[1] = 0x4B
        bytes[2] = 0x03
        bytes[3] = 0x04
        return File(updatesDir, name).apply { writeBytes(bytes) }
    }

    private companion object {
        const val VALID_APK_SIZE = 120_000L
    }
}
