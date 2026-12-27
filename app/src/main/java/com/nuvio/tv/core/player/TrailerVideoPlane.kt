package com.nuvio.tv.core.player

import com.nuvio.tv.core.image.HomeLoadLevel
import java.util.Locale

/**
 * Where Home and details trailers are drawn. TEXTURE copies every frame into the interface; SURFACE gives the
 * trailer its own hardware video plane under the interface, the way the main player does.
 */
enum class TrailerVideoPlane(val logName: String) {
    TEXTURE("texture"),
    SURFACE("surface");

    /** A video plane is shown fully or not at all: a fading layer would hide it instead of fading it. */
    fun shownAlpha(alpha: Float): Float = if (this == SURFACE) (if (alpha > 0f) 1f else 0f) else alpha

    companion object {
        const val PROPERTY = "debug.arc.trailer.plane"

        /**
         * A small box shows trailers on their own plane: copying each video frame into the interface redraws the whole
         * page with it. `adb shell setprop debug.arc.trailer.plane texture` (or surface) overrides it for testing.
         */
        fun current(): TrailerVideoPlane = fromProperty(read()) ?: defaultFor(HomeLoadLevel.current)

        internal fun defaultFor(level: HomeLoadLevel): TrailerVideoPlane =
            if (level == HomeLoadLevel.Small) SURFACE else TEXTURE

        internal fun fromProperty(value: String?): TrailerVideoPlane? =
            when (value?.trim()?.lowercase(Locale.ROOT)) {
                "surface", "1" -> SURFACE
                "texture" -> TEXTURE
                else -> null
            }

        private fun read(): String? = runCatching {
            Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java, String::class.java)
                .invoke(null, PROPERTY, "") as? String
        }.getOrNull()
    }
}
