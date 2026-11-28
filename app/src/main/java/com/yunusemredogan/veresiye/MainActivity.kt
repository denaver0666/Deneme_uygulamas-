package com.yunusemredogan.veresiye

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunusemredogan.veresiye.ui.setup.SetupStatusScreen
import com.yunusemredogan.veresiye.ui.setup.SetupStatusViewModel
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VeresiyeDefteriTheme {
                val statusViewModel: SetupStatusViewModel = viewModel()
                val databaseState by statusViewModel.databaseState.collectAsStateWithLifecycle()
                SetupStatusScreen(
                    databaseState = databaseState,
                    onRetryOpen = statusViewModel::retryOpen,
                )
            }
        }
    }
}
