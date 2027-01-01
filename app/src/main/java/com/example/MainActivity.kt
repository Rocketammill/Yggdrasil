package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.di.AppContainer
import com.example.ui.navigation.YggdrasilNavHost
import com.example.ui.theme.YggdrasilTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = AppContainer(applicationContext)

        setContent {
            val settings by remember { appContainer.currentSettings }.collectAsStateWithLifecycle()
            YggdrasilTheme(themePreference = settings.themePreference) {
                YggdrasilNavHost(appContainer = appContainer)
            }
        }
    }
}
