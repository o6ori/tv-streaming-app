package com.nuvio.tv.core.profile

import android.app.Application
import android.graphics.Bitmap
import com.nuvio.tv.core.party.PartyAvatars
import com.nuvio.tv.domain.model.UserProfile
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfilePhotosTest {
    private val context = RuntimeEnvironment.getApplication()
    private val folder = File(context.filesDir, ProfilePhotos.FOLDER)

    private fun picture(colour: Int, format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG, side: Int = 40): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }.compress(format, 90, it)
    }.toByteArray()

    private fun profile(id: Int) = UserProfile(id = id, name = "P$id", avatarColorHex = "#fff")

    @Test
    fun `only a real picture of a sensible size is kept`() {
        assertTrue(ProfilePhotos.isPicture(picture(0xFFFF0000.toInt())))
        assertTrue(ProfilePhotos.isPicture(picture(1, Bitmap.CompressFormat.PNG)))
        assertFalse(ProfilePhotos.isPicture("<svg onload=alert(1)></svg>".toByteArray()))
        assertFalse(ProfilePhotos.isPicture(ByteArray(0)))
        assertFalse(ProfilePhotos.isPicture(picture(0xFFFF0000.toInt()) + ByteArray(ProfilePhotos.MAX_BYTES)))
        assertFalse(ProfilePhotos.isPicture(byteArrayOf(-1, -40, -1) + ByteArray(40)))
    }

    @Test
    fun `a profile shows its photo, also after a restart, and it goes with the profile`() {
        val avatars = LocalProfileAvatars(context)
        val ref = avatars.keepPhoto(picture(5))!!
        avatars.set(2, ref)
        val shown = LocalProfileAvatars(context).shown(profile(2)).avatarUrl!!
        assertTrue(shown.startsWith("file://") && File(shown.removePrefix("file://")).exists())
        assertTrue(LocalProfileAvatars.isLocalImage(shown))
        avatars.removeProfile(2)
        assertEquals(0, folder.list()!!.size)
        assertNull(LocalProfileAvatars(context).get(2))
    }

    @Test
    fun `a new photo replaces the old one, and another profile's stays`() {
        val avatars = LocalProfileAvatars(context)
        avatars.set(1, avatars.keepPhoto(picture(0xFFFF0000.toInt())))
        avatars.set(2, avatars.keepPhoto(picture(0xFF0000FF.toInt())))
        val old = avatars.get(1)
        avatars.set(1, avatars.keepPhoto(picture(0xFF00FF00.toInt(), side = 50)))
        assertEquals(2, folder.list()!!.size)
        assertNull(avatars.picture(old))
        avatars.clearAllProfiles()
        assertEquals(0, folder.list()!!.size)
    }

    @Test
    fun `a photo that is not on this box is no photo`() {
        val avatars = LocalProfileAvatars(context)
        avatars.set(1, "photo:" + "a".repeat(40))
        assertNull(avatars.get(1))
        assertFalse(ProfilePhotos.isPhoto("photo:../../shared_prefs/keys"))
        assertNull(avatars.picture("photo:../../shared_prefs/keys"))
        // What a watch party may send is only what is built in.
        assertFalse(PartyAvatars.isBundled("photo:" + "a".repeat(40)))
    }
}
