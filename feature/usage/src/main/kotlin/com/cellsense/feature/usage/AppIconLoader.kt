package com.cellsense.feature.usage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal object AppIconBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun put(packageName: String, bitmap: ImageBitmap) {
        cache.put(packageName, bitmap)
    }
}

@Composable
internal fun rememberAppIconBitmap(
    packageName: String,
    isSystemOrBackground: Boolean,
    ioDispatcher: CoroutineDispatcher,
): ImageBitmap? {
    val context = LocalContext.current
    val cached = remember(packageName, isSystemOrBackground) {
        if (isSystemOrBackground) null else AppIconBitmapCache.get(packageName)
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = cached, packageName, isSystemOrBackground) {
        if (isSystemOrBackground) {
            value = null
            return@produceState
        }
        AppIconBitmapCache.get(packageName)?.let { hit ->
            value = hit
            return@produceState
        }
        val loaded = withContext(ioDispatcher) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                val sizePx = 96
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
                bmp.asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            AppIconBitmapCache.put(packageName, loaded)
        }
        value = loaded
    }
    return bitmap
}
