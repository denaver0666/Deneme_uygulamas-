package com.yunusemredogan.veresiye.ui.setup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.domain.model.DatabaseOpenState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SetupStatusViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val _databaseState = MutableStateFlow<DatabaseOpenState>(DatabaseOpenState.Loading)
    val databaseState: StateFlow<DatabaseOpenState> = _databaseState.asStateFlow()

    init {
        openEncryptedDatabase()
    }

    fun retryOpen() {
        if (_databaseState.value is DatabaseOpenState.Loading) return
        openEncryptedDatabase()
    }

    private fun openEncryptedDatabase() {
        _databaseState.value = DatabaseOpenState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            val result = VeresiyeDatabaseProvider.openEncryptedDatabase(getApplication())
            _databaseState.value = when (result) {
                is DatabaseOpenResult.Opened -> DatabaseOpenState.Ready(result.cipherVersion)
                is DatabaseOpenResult.Failed -> DatabaseOpenState.Error(result.errorCode)
            }
        }
    }
}
