package com.damianrdev.sinapsis.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.damianrdev.sinapsis.data.Background
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Obtiene la imagen para los fondos basados en foto. */
class WallpaperSource(private val ctx: Context) {
    private val file = File(ctx.filesDir, "background.jpg")
    val hasPhoto get() = file.exists()

    suspend fun load(mode: Background, targetH: Int): Bitmap? = withContext(Dispatchers.IO) {
        when (mode) {
            Background.PHOTO -> if (file.exists()) runCatching { decode(ImageDecoder.createSource(file), targetH) }.getOrNull() else null
            else -> null
        }
    }

    private fun decode(src: ImageDecoder.Source, targetH: Int) = ImageDecoder.decodeBitmap(src) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val k = maxOf(info.size.height / (targetH * 1.12f), 1f)
        d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
    }

    /** Guarda una copia privada de la imagen elegida, ya reducida al tamaño útil. */
    suspend fun import(uri: Uri, targetH: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val b = decode(ImageDecoder.createSource(ctx.contentResolver, uri), targetH)
            val tmp = File(file.path + ".tmp")
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            tmp.renameTo(file)
        }.getOrDefault(false)
    }
}
