package com.alpwarestudio.scalelink

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.appcompat.app.AppCompatActivity
import com.alpwarestudio.scalelink.ui.MainViewModel
import com.alpwarestudio.scalelink.ui.ScaleLinkApp
import com.alpwarestudio.scalelink.ui.theme.ScaleLinkTheme

class MainActivity : AppCompatActivity() {
    private val container get() = (application as ScaleLinkApplication).container
    private val viewModel by viewModels<MainViewModel> { MainViewModel.Factory(container) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            ScaleLinkTheme(state.themeMode) {
                ScaleLinkApp(
                    viewModel,
                    container.healthConnectRepository
                )
            }
        }
    }
}
