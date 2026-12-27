package com.nuvio.tv.core.profile

import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest

/**
 * Photos people picked for their profile on their phone. They live in this TV's own files and nowhere else: a profile
 * refers to one as "photo:<name>", which means nothing outside this box.
 */
internal class ProfilePhotos(private val folder: File) {

    /** Keeps a picture and returns how a profile refers to it; null when it is no picture a profile can show. */
    fun keep(bytes: ByteArray): String? {
        if (!isPicture(bytes)) return null
        val name = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
        val file = File(folder, name)
        if (!file.exists()) {
            folder.mkdirs()
            val part = File(folder, "$name.part")
            runCatching { part.writeBytes(bytes) }.onFailure { part.delete() }.getOrNull() ?: return null
            if (!part.renameTo(file)) return null
        }
        return PREFIX + name
    }

    fun file(ref: String?): File? = ref?.takeIf(::isPhoto)?.let { File(folder, it.removePrefix(PREFIX)) }?.takeIf(File::exists)

    /** Drops every photo no profile uses any more. */
    fun keepOnly(refs: Collection<String>) {
        val used = refs.mapTo(mutableSetOf()) { it.removePrefix(PREFIX) }
        folder.listFiles()?.forEach { if (it.name !in used) it.delete() }
    }

    companion object {
        const val FOLDER = "profile_photos"
        const val MAX_BYTES = 400 * 1024
        private const val MAX_SIDE = 2048
        private const val PREFIX = "photo:"
        private val REF = Regex("photo:[0-9a-f]{40}")

        fun isPhoto(ref: String?): Boolean = ref != null && REF.matches(ref)

        /** A JPEG or PNG of a sensible size, by what is in it rather than by what it calls itself. */
        fun isPicture(bytes: ByteArray): Boolean {
            if (bytes.size !in 16..MAX_BYTES) return false
            val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
            val png = PNG.indices.all { bytes[it] == PNG[it] }
            if (!jpeg && !png) return false
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            return size.outWidth in 1..MAX_SIDE && size.outHeight in 1..MAX_SIDE
        }

        private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}
