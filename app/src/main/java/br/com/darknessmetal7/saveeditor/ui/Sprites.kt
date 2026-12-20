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
 * Sprites embutidos: assets/sprites.zip (1.025 espécies + 289
 * formas, os mesmos do Editor V2). Nada é baixado. A chave é o
 * caminho completo do zip: só pelo nome, "formas/003.png"
 * sobrescreveria a espécie nº 3.
 */
object Sprites {
    private var pngBytes: Map<String, ByteArray> = emptyMap()
    private val cache = LruCache<String, Bitmap>(128)

    /**
     * Forma do Editor (0–288) -> sprite global da forma na Pokédex
     * (mesmo mapa de formas_sprites.h do Editor V2); -1 = sem
     * sprite próprio, mostra o da espécie base.
     */
    private val FORMA_SPRITE = intArrayOf(
        1, 3, 4, 6, 8, 9, 29, 38, 44, 51, 54, 58,
        61, 67, 68, 72, 75, 77, 78, 82, 83, 84, 85, 86,
        89, 90, 91, 92, 93, 94, 95, 96, 97, 101, 103, 105,
        106, 107, 108, 109, 112, 119, 120, 123, 125, 126, 142, 198,
        13, 14, 18, 31, 52, 66, 69, 71, 81, 102, 104, 116,
        121, 124, 127, 135, 137, 139, 141, 143, 151, 156, 157, 159,
        168, 169, 172, 173, 175, 180, 181, 182, 183, 197, 201, 209,
        224, 230, 231, 251, 273, 275, 282, 10, 11, 15, 16, 17,
        19, 20, 21, 22, 24, 26, 32, 33, 34, 41, 42, 48,
        49, 25, 35, 36, 37, 39, 40, 50, 53, 63, 64, 65,
        74, 80, 87, 88, 147, 148, 152, 158, 27, 28, 46, 47,
        70, 76, 79, 140, 144, 154, 155, 160, 184, 185, 192, 200,
        -1, -1, -1, -1, -1, -1, 56, 57, 55, 73, 0, 2,
        5, 7, 12, 23, 30, 43, 45, 59, 60, 62, 153, 233,
        234, 235, 236, 237, 238, 239, 240, 241, 242, 246, 248, 250,
        249, 255, 256, -1, 261, 262, 232, -1, -1, -1, -1, -1,
        -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
        -1, 128, 131, 130, 132, 129, 113, 114, 115, 117, 118, 138,
        136, 149, 161, 162, 165, 164, 167, 166, 179, 187, 186, 188,
        190, 189, 191, 199, 208, 207, 206, 220, 223, 226, 225, 227,
        194, 196, 171, 205, 245, 244, 243, 254, 260, -1, 267, 257,
        258, 259, 264, 263, 294, 292, 293, 296, 295, 265, -1, -1,
        -1, -1, -1, -1, -1, 100, -1, -1, -1, 145, 146, 266,
        253, 269, 270, 274, 276, 279, 281, 283, 268, 252, -1, -1,
        -1
    )

    @Synchronized
    fun ensureLoaded(context: Context): Int {
        if (pngBytes.isNotEmpty()) return pngBytes.size
        val map = HashMap<String, ByteArray>()
        context.assets.open("sprites.zip").use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".png")) {
                        map[entry.name] = zip.readBytes()
                    }
                    entry = zip.nextEntry
                }
            }
        }
        pngBytes = map
        return map.size
    }

    @Synchronized
    fun bitmap(dex: Int): Bitmap? = bitmapCaminho("sprites/%04d.png".format(dex))

    /** Sprite próprio da forma [indiceForma] (lista do Editor). */
    @Synchronized
    fun bitmapForma(indiceForma: Int, dex: Int): Bitmap? {
        val global = FORMA_SPRITE.getOrElse(indiceForma) { -1 }
        if (global < 0) return bitmap(dex)
        return bitmapCaminho("sprites/formas/%03d.png".format(global))
            ?: bitmap(dex)
    }

    private fun bitmapCaminho(caminho: String): Bitmap? {
        cache.get(caminho)?.let { return it }
        val bytes = pngBytes[caminho] ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        cache.put(caminho, bmp)
        return bmp
    }
}

@Composable
fun SpriteImage(
    dex: Int,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
    indiceForma: Int = -1
) {
    val bmp = remember(dex, indiceForma) {
        if (indiceForma >= 0) Sprites.bitmapForma(indiceForma, dex)
        else Sprites.bitmap(dex)
    }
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
