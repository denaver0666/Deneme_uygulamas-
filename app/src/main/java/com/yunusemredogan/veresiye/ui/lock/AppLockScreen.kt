package com.yunusemredogan.veresiye.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.LockAuthFailureReason
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

/**
 * Uygulama kilitliyken tüm ayrı pencere bileşenlerinin (AlertDialog, DatePickerDialog, Snackbar)
 * kapatılmasını ve alttaki içeriğin gizlenmesini sağlayan kök durum.
 */
val LocalAppLocked = compositionLocalOf { false }

/**
 * Kilitliyken tüm ekranı kaplayan, geri tuşunu kilitleyen ve alttaki hiçbir içeriği
 * göstermeyen/dokundurtmayan tam ekran kilit ekranı.
 */
@Composable
fun AppLockScreen(
    uiState: AppLockAndSettingsUiState,
    onRequestUnlock: () -> Unit,
    onOpenDeviceSecuritySettings: () -> Unit,
    onDisableLockAsRecovery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Geri tuşu kilit ekranını ASLA aşamaz ve alttaki ekrana dönemez.
    BackHandler(enabled = true) {
        // Bilinçli olarak boş bırakıldı: kilit aşılmaz.
    }

    // Her yeni kilitlenmede (ekran döndürmede tekrarlanmadan) kimlik doğrulama penceresini bir kez aç.
    var lastHandledPromptId by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(uiState.lockPromptRequestId, uiState.isDeviceSecure) {
        if (uiState.isDeviceSecure &&
            uiState.lockPromptRequestId > 0 &&
            uiState.lockPromptRequestId != lastHandledPromptId
        ) {
            lastHandledPromptId = uiState.lockPromptRequestId
            onRequestUnlock()
        }
    }

    val semanticColors = VeresiyeTheme.semanticColors
    val showNoDeviceLockRecovery = uiState.canShowDisableLockRecovery

    Surface(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Alt katmana herhangi bir dokunma geçmesini engelle
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
            .testTag("app_lock_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (showNoDeviceLockRecovery) {
                        semanticColors.warningContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.size(84.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (showNoDeviceLockRecovery) {
                                Icons.Rounded.WarningAmber
                            } else {
                                Icons.Rounded.Lock
                            },
                            contentDescription = stringResource(R.string.cd_lock_icon),
                            tint = if (showNoDeviceLockRecovery) {
                                semanticColors.warning
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(42.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(
                        if (showNoDeviceLockRecovery) {
                            R.string.lock_screen_no_device_lock_title
                        } else {
                            R.string.lock_screen_title
                        },
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("app_lock_title"),
                )

                Text(
                    text = stringResource(
                        if (showNoDeviceLockRecovery) {
                            R.string.lock_screen_no_device_lock_desc
                        } else {
                            R.string.lock_screen_desc
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                if (showNoDeviceLockRecovery) {
                    // YALNIZCA KeyguardManager.isDeviceSecure == false olduğunda görünür
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onOpenDeviceSecuritySettings,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("lock_open_security_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.lock_screen_open_device_settings),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    OutlinedButton(
                        onClick = onDisableLockAsRecovery,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("lock_disable_recovery_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.lock_screen_disable_and_enter),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else {
                    val errorRes = when (uiState.lockFailureReason) {
                        LockAuthFailureReason.NONE -> null
                        LockAuthFailureReason.USER_CANCELLED -> R.string.lock_screen_error_cancelled
                        LockAuthFailureReason.LOCKOUT -> R.string.lock_screen_error_lockout
                        LockAuthFailureReason.TEMPORARY_ERROR,
                        LockAuthFailureReason.HARDWARE_UNAVAILABLE,
                        -> R.string.lock_screen_error_temporary
                    }

                    if (errorRes != null) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lock_screen_error_banner"),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(
                                containerColor = semanticColors.warningContainer,
                            ),
                            border = BorderStroke(1.dp, semanticColors.warning.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = stringResource(errorRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = semanticColors.onWarningContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onRequestUnlock,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("unlock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.lock_screen_unlock_button),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}
