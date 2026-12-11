package br.com.darknessmetal7.saveeditor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import br.com.darknessmetal7.saveeditor.ui.App
import br.com.darknessmetal7.saveeditor.ui.PokemonSaveEditorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PokemonSaveEditorTheme {
                App()
            }
        }
    }
}
