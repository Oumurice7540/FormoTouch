package com.formotouch.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import com.formotouch.app.ui.FormoTouchScreen
import com.formotouch.app.ui.theme.FormoTouchTheme
import com.formotouch.app.viewmodel.FormoTouchViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: FormoTouchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // Keep screen awake during touch guidance so TalkBack & camera tracking never sleep mid-task
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            FormoTouchTheme {
                FormoTouchScreen(viewModel = viewModel)
            }
        }
    }
}
