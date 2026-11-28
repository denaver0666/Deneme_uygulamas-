package com.yunusemredogan.veresiye

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yunusemredogan.veresiye.ui.setup.StageOneSetupScreen
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VeresiyeDefteriTheme {
                StageOneSetupScreen()
            }
        }
    }
}
