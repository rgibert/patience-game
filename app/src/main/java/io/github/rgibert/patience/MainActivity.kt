package io.github.rgibert.patience

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.rgibert.patience.ui.GameScreen
import io.github.rgibert.patience.ui.GameViewModel
import io.github.rgibert.patience.ui.PatienceTheme

class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PatienceTheme {
                GameScreen(viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.persist()
    }
}
