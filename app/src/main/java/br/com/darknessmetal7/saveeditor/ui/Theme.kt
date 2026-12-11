package br.com.darknessmetal7.saveeditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Tema escuro preto+roxo do DarknessMetal7. */
val Roxo = Color(0xFF9D4EDD)
val RoxoClaro = Color(0xFFC77DFF)
val Fundo = Color(0xFF0B0614)
val Superficie = Color(0xFF1A0F2E)
val Superficie2 = Color(0xFF241543)
val VermelhoVitrine = Color(0xFFFF5252)
val VerdeOk = Color(0xFF69F0AE)
val AmareloAviso = Color(0xFFFFD740)

private val Esquema = darkColorScheme(
    primary = Roxo,
    onPrimary = Color.White,
    primaryContainer = Superficie2,
    onPrimaryContainer = RoxoClaro,
    secondary = RoxoClaro,
    background = Fundo,
    onBackground = Color(0xFFEDE7F6),
    surface = Superficie,
    onSurface = Color(0xFFEDE7F6),
    surfaceVariant = Superficie2,
    onSurfaceVariant = Color(0xFFCDBCE8),
    error = VermelhoVitrine,
    outline = Color(0xFF4A2C7A),
)

@Composable
fun PokemonSaveEditorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Esquema, content = content)
}
