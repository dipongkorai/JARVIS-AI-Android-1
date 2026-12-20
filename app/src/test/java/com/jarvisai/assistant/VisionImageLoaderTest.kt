package com.jarvisai.assistant

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.utils.VisionImageLoader
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VisionImageLoaderTest {

    @Test
    fun rejectsEmptyBytes() {
        val result = VisionImageLoader.decodeAndScaleBytes(ByteArray(0))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("empty", ignoreCase = true))
    }

    @Test
    fun rejectsUndecodableBytes() {
        val result = VisionImageLoader.decodeAndScaleBytes(byteArrayOf(1, 2, 3, 4, 5))
        assertTrue(result.isFailure)
    }

    @Test
    fun unreadableUriFailsSafely() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val uri = Uri.parse("content://missing.images/1")
        val result = VisionImageLoader.loadAndValidateBitmap(context, uri)
        assertTrue(result.isFailure)
    }
}
