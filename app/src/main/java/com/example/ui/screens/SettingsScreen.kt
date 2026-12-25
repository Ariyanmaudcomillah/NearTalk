package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.bluetooth.LocalHotspotInfo
import com.example.data.local.entities.DeviceEntity
import com.example.data.repository.AppThemeMode
import com.example.data.repository.ChatWallpaper
import com.example.data.repository.UserProfile
import com.example.sync.MultiDeviceSyncState
import com.example.ui.components.AvatarBadge
import com.example.ui.components.NearCompanyFooter
import com.example.ui.theme.CrimsonError
import com.example.ui.viewmodel.PendingBackupRestore
import com.example.util.AppLanguage
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings
import com.example.util.PinLockUtils
import com.example.util.ShareAppUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    userProfile: UserProfile,
    localFingerprint: String,
    localQrPayload: String,
    qrStatusMessage: String?,
    trustedDevices: List<DeviceEntity>,
    blockedDevices: List<DeviceEntity>,
    backupStatusMessage: String? = null,
    pendingBackupRestore: PendingBackupRestore? = null,
    syncState: MultiDeviceSyncState = MultiDeviceSyncState(),
    localWifiIp: String? = null,
    localHotspotInfo: LocalHotspotInfo = LocalHotspotInfo(),
    onDismissBackupStatus: () -> Unit = {},
    onEditProfile: () -> Unit,
    onToggleAutoAcceptTrusted: (Boolean) -> Unit = {},
    onToggleAutoReconnectBoost: (Boolean) -> Unit = {},
    onToggleNotifications: (Boolean) -> Unit,
    onToggleReadReceipts: (Boolean) -> Unit,
    onToggleProximityAlert: (Boolean) -> Unit = {},
    onToggleAutoAcceptFindRequests: (Boolean) -> Unit = {},
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectChatWallpaper: (ChatWallpaper) -> Unit = {},
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onEnableAppLockPin: (String) -> Boolean = { false },
    onDisableAppLockPin: () -> Unit = {},
    onToggleUseDeviceBiometric: (Boolean) -> Unit = {},
    onExportEncryptedBackup: (Uri, String) -> Unit = { _, _ -> },
    onInspectRestoreBackup: (Uri, String) -> Unit = { _, _ -> },
    onConfirmPendingRestore: () -> Unit = {},
    onDismissBackupPreview: () -> Unit = {},
    onImportEncryptedBackup: (Uri, String) -> Unit = { _, _ -> },
    onStartSyncHostSession: () -> Unit = {},
    onRefreshSyncHostQr: () -> Unit = {},
    onStartHotspotForSync: () -> Unit = {},
    onConnectAndSync: (String, Int, String, Boolean) -> Unit = { _, _, _, _ -> },
    onStopSyncSession: () -> Unit = {},
    onSetCustomRingtone: (String?, String?) -> Unit = { _, _ -> },
    onPairWithQr: (String) -> Unit,
    onDismissQrStatus: () -> Unit,
    onRemoveTrust: (String) -> Unit = {},
    onUnblockDevice: (String) -> Unit,
    onOpenConnections: () -> Unit = {},
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val isBn = userProfile.appLanguage == AppLanguage.BENGALI

    var showQrDialog by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showMultiSyncDialog by remember { mutableStateOf(false) }

    var showPinSetupDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinConfirmInput by remember { mutableStateOf("") }
    var pinSetupError by remember { mutableStateOf<String?>(null) }

    var pendingBackupExportPassword by remember { mutableStateOf<String?>(null) }
    var showExportPasswordDialog by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var backupPasswordInput by remember { mutableStateOf("") }

    val offlineBlocked = remember(blockedDevices) { blockedDevices.filterNot { it.isOnlinePeer } }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val pw = pendingBackupExportPassword
        pendingBackupExportPassword = null
        if (uri != null && !pw.isNullOrBlank()) {
            onExportEncryptedBackup(uri, pw)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            backupPasswordInput = ""
            pendingRestoreUri = uri
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("settings_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        ) {
            item {
                Text(
                    text = strings.settingsTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            if (!backupStatusMessage.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = backupStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissBackupStatus) { Text(strings.ok) }
                        }
                    }
                }
            }

            if (!qrStatusMessage.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = qrStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissQrStatus) { Text(strings.ok) }
                        }
                    }
                }
            }

            // WhatsApp-style Profile Header Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditProfile)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag("settings_edit_profile_card"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AvatarBadge(
                        name = userProfile.displayName.ifBlank { "NT" },
                        imagePath = userProfile.profileImagePath,
                        size = 58.dp,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userProfile.displayName.ifBlank { "NEAR TALK" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isBn) "প্রোফাইল এডিট করুন" else "Tap to edit profile",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { showQrDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_qr_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = "My QR Code",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            }

            // Connections (Hotspot / Wi-Fi Direct, Same Wi-Fi, Bluetooth)
            item {
                SimpleActionRow(
                    icon = Icons.Rounded.Radar,
                    title = strings.settingsConnectionsTitle,
                    subtitle = strings.settingsConnectionsSubtitle,
                    modifier = Modifier.testTag("settings_connections_row"),
                    onClick = onOpenConnections,
                )
                SimpleRowDivider()
            }

            // 1. Language Row (1-tap switch EN <-> বাংলা)
            item {
                val nextLang = if (isBn) AppLanguage.ENGLISH else AppLanguage.BENGALI
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectAppLanguage(nextLang) }
                        .padding(horizontal = 20.dp, vertical = 15.dp)
                        .testTag("language_chip_${nextLang.code}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.appLanguageLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = userProfile.appLanguage.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = nextLang.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                SimpleRowDivider()
            }

            // 2. Dark Mode Switch
            item {
                val isDarkSelected = userProfile.themeMode == AppThemeMode.DARK
                SimpleSwitchRow(
                    icon = Icons.Rounded.DarkMode,
                    title = if (isBn) "ডার্ক মোড" else "Dark Mode",
                    subtitle = if (isDarkSelected) {
                        if (isBn) "চালু আছে" else "On"
                    } else {
                        if (isBn) "বন্ধ আছে" else "Off"
                    },
                    checked = isDarkSelected,
                    modifier = Modifier.testTag("theme_switch"),
                    onCheckedChange = { enabled ->
                        onSelectThemeMode(if (enabled) AppThemeMode.DARK else AppThemeMode.LIGHT)
                    },
                )
                SimpleRowDivider()
            }

            // 3. Notifications Switch
            item {
                SimpleSwitchRow(
                    icon = Icons.Rounded.Notifications,
                    title = if (isBn) "নোটিফিকেশন" else "Notifications",
                    subtitle = if (isBn) "মেসেজ ও কল এলার্ট" else "Message & call alerts",
                    checked = userProfile.notificationsEnabled,
                    onCheckedChange = onToggleNotifications,
                )
                SimpleRowDivider()
            }

            // 4. Privacy & App Lock (opens clean Bottom Sheet)
            item {
                SimpleActionRow(
                    icon = Icons.Rounded.Lock,
                    title = strings.privacySecuritySection,
                    subtitle = if (userProfile.appLockEnabled) {
                        if (isBn) "PIN লক চালু আছে" else "PIN lock active"
                    } else {
                        if (isBn) "অ্যাপ লক, রিড রিসিট, ব্লক" else "App lock, read receipts, blocked"
                    },
                    onClick = { showPrivacySheet = true },
                )
                SimpleRowDivider()
            }

            // 5. Chat Backup (opens clean Bottom Sheet)
            item {
                SimpleActionRow(
                    icon = Icons.Rounded.Backup,
                    title = strings.backupSection,
                    subtitle = if (isBn) "ব্যাকআপ সেভ ও রিস্টোর" else "Save or restore offline backup",
                    onClick = { showBackupSheet = true },
                )
                SimpleRowDivider()
            }

            // 6. Multi-Device Sync (Phone <-> Tablet over Wi-Fi/Hotspot)
            item {
                SimpleActionRow(
                    icon = Icons.Rounded.DevicesOther,
                    title = strings.multiDeviceSyncTitle,
                    subtitle = strings.multiDeviceSyncSubtitle,
                    modifier = Modifier.testTag("settings_multi_device_sync_row"),
                    onClick = { showMultiSyncDialog = true },
                )
                SimpleRowDivider()
            }

            // 6. Share NEAR TALK Offline (APK)
            item {
                SimpleActionRow(
                    icon = Icons.Rounded.Share,
                    title = strings.shareAppOffline,
                    subtitle = strings.shareAppOfflineDesc,
                    onClick = { ShareAppUtils.shareApkViaSystem(context) },
                )
                SimpleRowDivider()
            }

            // Brand & Company Footer
            item {
                Spacer(modifier = Modifier.height(22.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "NEAR TALK • v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    NearCompanyFooter(darkBackground = false)
                }
            }
        }
    }

    if (showPrivacySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPrivacySheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = strings.privacySecuritySection,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(10.dp))

                SimpleSwitchRow(
                    icon = Icons.Rounded.Lock,
                    title = strings.appLockTitle,
                    subtitle = strings.appLockSubtitle,
                    checked = userProfile.appLockEnabled,
                    onCheckedChange = { enable ->
                        if (enable) {
                            pinInput = ""
                            pinConfirmInput = ""
                            pinSetupError = null
                            showPinSetupDialog = true
                        } else {
                            onDisableAppLockPin()
                        }
                    },
                )
                if (userProfile.appLockEnabled) {
                    SimpleActionRow(
                        icon = Icons.Rounded.Pin,
                        title = strings.changePinTitle,
                        subtitle = "4–6 digit PIN",
                        onClick = {
                            pinInput = ""
                            pinConfirmInput = ""
                            pinSetupError = null
                            showPinSetupDialog = true
                        },
                    )
                    SimpleSwitchRow(
                        icon = Icons.Rounded.Fingerprint,
                        title = strings.biometricUnlockTitle,
                        subtitle = strings.biometricUnlockSubtitle,
                        checked = userProfile.useDeviceBiometric,
                        onCheckedChange = onToggleUseDeviceBiometric,
                    )
                }
                SimpleSwitchRow(
                    icon = Icons.Rounded.Visibility,
                    title = if (isBn) "রিড রিসিট (নীল টিক)" else "Read Receipts",
                    subtitle = if (isBn) "মেসেজ দেখলে ডেলিভারি চিহ্ন দেখাবে" else "Show when messages are read",
                    checked = userProfile.readReceiptsEnabled,
                    onCheckedChange = onToggleReadReceipts,
                )
                SimpleSwitchRow(
                    icon = Icons.Rounded.Radar,
                    title = strings.findAutoAcceptTitle,
                    subtitle = strings.findAutoAcceptSubtitle,
                    checked = userProfile.autoAcceptFindRequests,
                    onCheckedChange = onToggleAutoAcceptFindRequests,
                )
                if (offlineBlocked.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (isBn) "ব্লক করা তালিকা (${offlineBlocked.size})" else "Blocked (${offlineBlocked.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = CrimsonError,
                        fontWeight = FontWeight.Bold,
                    )
                    offlineBlocked.forEach { device ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = CrimsonError,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = device.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onUnblockDevice(device.id) }) {
                                Text(if (isBn) "আনব্লক" else "Unblock")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBackupSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBackupSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = strings.backupSection,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                SimpleActionRow(
                    icon = Icons.Rounded.Backup,
                    title = strings.exportBackupTitle,
                    subtitle = strings.exportBackupSubtitle,
                    onClick = {
                        showBackupSheet = false
                        backupPasswordInput = ""
                        showExportPasswordDialog = true
                    },
                )
                SimpleRowDivider()
                SimpleActionRow(
                    icon = Icons.Rounded.Restore,
                    title = strings.restoreBackupTitle,
                    subtitle = strings.restoreBackupSubtitle,
                    onClick = {
                        showBackupSheet = false
                        importBackupLauncher.launch(arrayOf("*/*"))
                    },
                )
            }
        }
    }

    if (showQrDialog) {
        QrPairingDialog(
            displayName = userProfile.displayName.ifBlank { "NEAR TALK" },
            fingerprint = localFingerprint,
            qrPayload = localQrPayload,
            initialTab = 0,
            onQrScanned = onPairWithQr,
            onDismiss = { showQrDialog = false },
        )
    }

    if (showPinSetupDialog) {
        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text(strings.appLockTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("PIN (4–6 digits)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_pin_input"),
                    )
                    OutlinedTextField(
                        value = pinConfirmInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinConfirmInput = it },
                        label = { Text("Confirm PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_pin_confirm_input"),
                    )
                    pinSetupError?.takeIf { it.isNotBlank() }?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonError,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            !PinLockUtils.isValidPinFormat(pinInput) ->
                                pinSetupError = "Enter 4 to 6 numeric digits."
                            pinInput != pinConfirmInput ->
                                pinSetupError = "PINs do not match."
                            else -> {
                                onEnableAppLockPin(pinInput)
                                showPinSetupDialog = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("settings_pin_save_button"),
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinSetupDialog = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    if (showExportPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showExportPasswordDialog = false },
            title = { Text(strings.exportBackupTitle, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = backupPasswordInput,
                    onValueChange = { backupPasswordInput = it },
                    label = { Text("Backup Password (4+ chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_export_password_input"),
                )
            },
            confirmButton = {
                Button(
                    enabled = backupPasswordInput.length >= 4,
                    onClick = {
                        pendingBackupExportPassword = backupPasswordInput
                        showExportPasswordDialog = false
                        exportBackupLauncher.launch("neartalk_backup_${System.currentTimeMillis() / 1000L}.neartalk")
                    },
                    modifier = Modifier.testTag("backup_export_confirm_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportPasswordDialog = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    pendingRestoreUri?.let { restoreUri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text(strings.restoreBackupTitle, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = backupPasswordInput,
                    onValueChange = { backupPasswordInput = it },
                    label = { Text("Backup Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_restore_password_input"),
                )
            },
            confirmButton = {
                Button(
                    enabled = backupPasswordInput.length >= 4,
                    onClick = {
                        val pw = backupPasswordInput
                        pendingRestoreUri = null
                        backupPasswordInput = ""
                        onInspectRestoreBackup(restoreUri, pw)
                    },
                    modifier = Modifier.testTag("backup_restore_confirm_button"),
                ) {
                    Text(strings.backupContinueInspectButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    pendingBackupRestore?.let { pending ->
        val summary = pending.summary
        AlertDialog(
            onDismissRequest = onDismissBackupPreview,
            title = { Text(strings.backupPreviewTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${summary.accountName} (v${summary.formatVersion}) • ${DateTimeUtils.formatFullDateTime(summary.exportedAt)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${strings.backupMessagesCountLabel}: ${summary.messagesCount}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "${strings.backupGroupsCountLabel}: ${summary.groupsCount}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "${strings.backupContactsCountLabel}: ${summary.devicesCount}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "${strings.backupTranscriptsCountLabel}: ${summary.transcriptsCount}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "${strings.backupCallsCountLabel}: ${summary.callsCount}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmPendingRestore,
                    modifier = Modifier.testTag("backup_preview_restore_confirm_button"),
                ) {
                    Text(strings.backupConfirmRestoreButton)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissBackupPreview) {
                    Text(strings.cancel)
                }
            },
        )
    }

    if (showMultiSyncDialog) {
        MultiDeviceSyncDialog(
            syncState = syncState,
            localWifiIp = localWifiIp,
            localHotspotInfo = localHotspotInfo,
            onStartHostSession = onStartSyncHostSession,
            onRefreshHostQr = onRefreshSyncHostQr,
            onStartHotspot = onStartHotspotForSync,
            onConnectAndSync = onConnectAndSync,
            onStopSync = onStopSyncSession,
            onDismiss = { showMultiSyncDialog = false },
        )
    }
}

@Composable
private fun SimpleRowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        modifier = Modifier.padding(start = 62.dp, end = 20.dp),
    )
}

@Composable
private fun SimpleActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SimpleSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
