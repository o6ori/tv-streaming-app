package com.nuvio.tv.smoke

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.server.PhonePageServer
import java.io.ByteArrayOutputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** A profile's own picture: it shows in the menu, and the editor offers to change it. */
@RunWith(RobolectricTestRunner::class)
class ProfilePhotoWalkTest : AppWalk() {
    private fun photo(colour: Int): ByteArray {
        val photo = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
        Canvas(photo).drawCircle(200f, 170f, 90f, Paint().apply { color = 0xFFF2CC8F.toInt() })
        return ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
    }

    /** What a phone reads in the code of the pop-up on top. */
    private fun ActivityScenario<out MainActivity>.scannedCode(): String {
        var text = ""
        onActivity {
            val view = checkNotNull(ShadowDialog.getLatestDialog()?.window).decorView
            val shown = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            val pixels = IntArray(shown.width * shown.height).also { shown.getPixels(it, 0, shown.width, 0, 0, shown.width, shown.height) }
            text = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(shown.width, shown.height, pixels)))).text
        }
        return text
    }

    @Test
    fun aPhotoFromThePhoneShowsWhereTheProfileDoes() = walk { app ->
        app.onActivity { it.localProfileAvatars.set(1, it.localProfileAvatars.keepPhoto(photo(0xFFE07A5F.toInt()))) }
        app.settle(20)
        app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
        repeat(2) { app.press(KeyEvent.KEYCODE_DPAD_LEFT, 4) }
        app.picture("f1-menu")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 30)
        app.picture("f2-profile")
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 10)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 30)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.pressInPopUp(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
        app.picture("f3-editor")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.pictureOfPopUp("f4-code")

        val code = Uri.parse(app.scannedCode())
        assertEquals("/", code.path)
        val phone = OkHttpClient()
        fun send(word: String) = phone.newCall(
            Request.Builder().url("http://127.0.0.1:${code.port}/send").header(PhonePageServer.WORD_HEADER, word)
                .post(photo(0xFF3D7EA6.toInt()).toRequestBody()).build()
        ).execute().use { it.code }
        assertEquals(403, send("guess"))
        assertEquals(200, send(checkNotNull(code.getQueryParameter("t"))))
        app.settle(40)
        app.picture("f5-chosen")
        var before: String? = null
        app.onActivity { before = it.localProfileAvatars.avatars.value[1] }
        // Up twice and right from the photo's button is "Save".
        listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT).forEach { app.press(it, 6) }
        app.picture("f6-save")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("f7-saved")
        app.onActivity { assertNotEquals("Saving did not change the picture", before, it.localProfileAvatars.avatars.value[1]) }
    }
}
