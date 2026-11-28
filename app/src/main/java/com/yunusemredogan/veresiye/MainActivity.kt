package com.yunusemredogan.veresiye

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunusemredogan.veresiye.ui.app.AppDatabaseState
import com.yunusemredogan.veresiye.ui.app.DatabaseErrorScreen
import com.yunusemredogan.veresiye.ui.app.DatabaseLoadingScreen
import com.yunusemredogan.veresiye.ui.app.VeresiyeAppViewModel
import com.yunusemredogan.veresiye.ui.app.VeresiyeNavGraph
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE yalnızca release (yayın) sürümünde açıktır; debug APK'da test ve ekran görüntüsü için kapalı tutulur.
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        }

        enableEdgeToEdge()
        setContent {
            VeresiyeDefteriTheme {
                val appViewModel: VeresiyeAppViewModel = viewModel()
                val databaseState by appViewModel.databaseState.collectAsStateWithLifecycle()

                when (val state = databaseState) {
                    AppDatabaseState.Loading -> {
                        DatabaseLoadingScreen()
                    }
                    is AppDatabaseState.Error -> {
                        DatabaseErrorScreen(
                            errorCode = state.code,
                            onRetryOpen = appViewModel::retryOpen,
                        )
                    }
                    is AppDatabaseState.Ready -> {
                        VeresiyeNavGraph(repository = state.repository)
                    }
                }
            }
        }
    }
}
