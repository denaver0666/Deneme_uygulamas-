package com.yunusemredogan.veresiye.ui.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.LocalLedgerRepository
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import com.yunusemredogan.veresiye.domain.repository.LedgerBackupStore
import com.yunusemredogan.veresiye.domain.repository.LedgerCsvStore
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AppDatabaseState {
    data object Loading : AppDatabaseState
    data class Ready(
        val repository: LedgerRepository,
        val backupStore: LedgerBackupStore,
        val csvStore: LedgerCsvStore,
    ) : AppDatabaseState
    data class Error(val code: DatabaseErrorCode) : AppDatabaseState
}

/**
 * Şifreli yerel veritabanını arka planda açar ve hazır olduğunda uygulamaya
 * LedgerRepository, LedgerBackupStore ve LedgerCsvStore sağlar. Hata halinde veritabanını asla sıfırlamaz.
 */
class VeresiyeAppViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val _databaseState = MutableStateFlow<AppDatabaseState>(AppDatabaseState.Loading)
    val databaseState: StateFlow<AppDatabaseState> = _databaseState.asStateFlow()

    init {
        openEncryptedDatabase()
    }

    fun retryOpen() {
        if (_databaseState.value is AppDatabaseState.Loading) return
        openEncryptedDatabase()
    }

    private fun openEncryptedDatabase() {
        _databaseState.value = AppDatabaseState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            val result = VeresiyeDatabaseProvider.openEncryptedDatabase(getApplication())
            _databaseState.value = when (result) {
                is DatabaseOpenResult.Opened -> {
                    val repo = LocalLedgerRepository(result.database)
                    AppDatabaseState.Ready(
                        repository = repo,
                        backupStore = repo,
                        csvStore = repo,
                    )
                }
                is DatabaseOpenResult.Failed -> {
                    AppDatabaseState.Error(result.errorCode)
                }
            }
        }
    }
}
