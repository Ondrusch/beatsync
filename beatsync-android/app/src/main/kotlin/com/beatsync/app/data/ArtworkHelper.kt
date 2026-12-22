package com.beatsync.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Extrai e faz cache leve da capa embutida real (APIC/covr) de arquivos MP3/M4A locais
 * e calcula a cor dominante escurecida para o degradê dinâmico do Player.
 */
object ArtworkHelper {

    private val thumbCache = object : LruCache<String, Bitmap>(48) {}
    private val colorCache = LruCache<String, Int>(64)

    suspend fun loadEmbeddedArt(context: Context, uriStr: String?, maxDim: Int = 256): Bitmap? {
        if (uriStr.isNullOrBlank()) return null
        val key = "${uriStr}_$maxDim"
        thumbCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    val uri = Uri.parse(uriStr)
                    if (uri.scheme == "file" && uri.path != null && File(uri.path!!).isFile) {
                        retriever.setDataSource(uri.path)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    val bytes = retriever.embeddedPicture ?: return@runCatching null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    var sample = 1
                    while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) {
                        sample *= 2
                    }
                    val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decOpts) ?: return@runCatching null
                    thumbCache.put(key, bmp)
                    bmp
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
    }

    /**
     * Extrai uma cor dominante rica e escurecida da capa para usar no degradê do Player em Tela Cheia.
     */
    fun extractDominantColor(uriKey: String, bitmap: Bitmap?): Color? {
        if (bitmap == null) return null
        colorCache.get(uriKey)?.let { return Color(it) }

        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null

        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val stepX = (w / 12).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val sat = maxC - minC
                // Dá peso maior a pixels com cor viva (evita fundo cinza/preto puro)
                val weight = if (sat > 35 && maxC > 40) 3L else 1L
                rSum += r * weight
                gSum += g * weight
                bSum += b * weight
                count += weight
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return null

        // Escurece para ~45% de brilho garantindo contraste excelente com texto branco
        val rFinal = ((rSum / count) * 0.45).toInt().coerceIn(14, 130)
        val gFinal = ((gSum / count) * 0.45).toInt().coerceIn(14, 130)
        val bFinal = ((bSum / count) * 0.45).toInt().coerceIn(14, 130)
        val argb = (0xFF shl 24) or (rFinal shl 16) or (gFinal shl 8) or bFinal
        colorCache.put(uriKey, argb)
        return Color(argb)
    }
}
