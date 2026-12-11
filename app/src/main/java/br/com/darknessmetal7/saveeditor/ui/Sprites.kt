package br.com.darknessmetal7.saveeditor.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.zip.ZipInputStream

/**
 * Sprites embutidos: assets/sprites.zip (1.025 PNGs, os mesmos do
 * Editor V2). Nada e baixado. Os bytes dos PNGs sao indexados na
 * primeira abertura (~1 MB) e os bitmaps decodificados ficam num
 * cache LRU pequeno.
 */
object Sprites {
    private var pngBytes: Map<Int, ByteArray> = emptyMap()
    private val cache = LruCache<Int, Bitmap>(128)

    @Synchronized
    fun ensureLoaded(context: Context): Int {
        if (pngBytes.isNotEmpty()) return pngBytes.size
        val map = HashMap<Int, ByteArray>()
        context.assets.open("sprites.zip").use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val dex = entry.name.substringAfterLast('/')
                        .removeSuffix(".png").toIntOrNull()
                    if (dex != null && dex in 1..1025) {
                        map[dex] = zip.readBytes()
                    }
                    entry = zip.nextEntry
                }
            }
        }
        pngBytes = map
        return map.size
    }

    @Synchronized
    fun bitmap(dex: Int): Bitmap? {
        cache.get(dex)?.let { return it }
        val bytes = pngBytes[dex] ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        cache.put(dex, bmp)
        return bmp
    }
}

@Composable
fun SpriteImage(dex: Int, size: Dp = 56.dp, modifier: Modifier = Modifier) {
    val bmp = remember(dex) { Sprites.bitmap(dex) }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Sprite do Pokémon #$dex",
            modifier = modifier.size(size),
        )
    } else {
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Text("#$dex")
        }
    }
}
