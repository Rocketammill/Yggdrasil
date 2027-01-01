package com.example.data.local

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class PdfPageRenderer {

    private val mutex = Mutex()
    private val bitmapCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun renderPage(
        filePath: String,
        pageIndex: Int,
        targetWidthPx: Int = 1080
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val cacheKey = "$filePath#$pageIndex#$targetWidthPx"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext Result.success(cached)
        }

        mutex.withLock {
            bitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withContext Result.success(cached)
            }
            runCatching {
                val file = File(filePath)
                require(file.exists()) { "PDF file is no longer available on device." }
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        require(renderer.pageCount > 0) { "PDF has no renderable pages." }
                        val clampedIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
                        renderer.openPage(clampedIndex).use { page ->
                            val scale = targetWidthPx.toFloat() / page.width.coerceAtLeast(1)
                            val targetHeight = (page.height * scale).toInt().coerceIn(200, 2400)
                            val bitmap = Bitmap.createBitmap(
                                targetWidthPx,
                                targetHeight,
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(
                                bitmap,
                                null,
                                null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            bitmapCache.put(cacheKey, bitmap)
                            bitmap
                        }
                    }
                }
            }
        }
    }
}
