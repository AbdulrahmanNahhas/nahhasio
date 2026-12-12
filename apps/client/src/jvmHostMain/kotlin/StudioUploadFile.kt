package io.nahhasio.client

import java.io.InputStream
import java.io.ByteArrayOutputStream

internal fun readStudioUpload(name: String, input: InputStream): StudioUpload {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (output.size() + count > studioUploadLimit) error("حجم الصورة يتجاوز ١٠ ميغابايت.")
        output.write(buffer, 0, count)
    }
    val bytes = output.toByteArray()
    fun starts(vararg signature: Int) =
        signature.indices.all { (bytes.getOrNull(it)?.toInt()?.and(255)) == signature[it] }
    val mime = when {
        starts(0xff, 0xd8) -> "image/jpeg"
        starts(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
        starts(0x47, 0x49, 0x46, 0x38) -> "image/gif"
        starts(0x52, 0x49, 0x46, 0x46) && bytes.size >= 12 &&
            bytes.decodeToString(8, 12) == "WEBP" -> "image/webp"
        else -> error("اختر صورة بصيغة JPEG أو PNG أو WebP أو GIF.")
    }
    return StudioUpload(name.ifBlank { "artwork" }, mime, bytes)
}
