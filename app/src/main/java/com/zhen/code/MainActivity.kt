package com.zhen.code

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.zhen.code.ui.ZhenCodeApp
import com.zhen.code.ui.theme.ZhenCodeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ZhenCodeTheme {
                ZhenCodeApp()
            }
        }
    }
}
