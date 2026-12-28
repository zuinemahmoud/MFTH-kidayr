package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MemoApp
import com.example.ui.MemoViewModel
import com.example.ui.theme.MemoTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MemoViewModel by viewModels {
        MemoViewModel.factory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            MemoTheme(
                themeMode = settings.themeMode,
                themePalette = settings.themePalette,
            ) {
                MemoApp(viewModel = viewModel)
            }
        }
    }
}
