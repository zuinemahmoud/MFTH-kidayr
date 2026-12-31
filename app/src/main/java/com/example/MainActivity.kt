package com.example

import android.content.Intent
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
        if (savedInstanceState == null) {
            viewModel.handleLaunchAction(intent?.action)
        }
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleLaunchAction(intent.action)
    }
}
