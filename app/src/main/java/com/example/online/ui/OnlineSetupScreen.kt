package com.example.online.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.online.OnlineLanguage
import com.example.online.OnlineScreenStep
import com.example.online.OnlineStrings
import com.example.online.OnlineUiState
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun OnlineSetupScreen(
    uiState: OnlineUiState,
    onBack: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOut: () -> Unit,
    onSaveAndSearch: (nickname: String, gender: String, authType: String) -> Unit,
    onCancelSearch: () -> Unit,
    onRenewAccount: () -> Unit,
    onDeleteAccount: () -> Unit,
    onOpenStep: (OnlineScreenStep) -> Unit,
    onClearMessages: () -> Unit,
) {
    val strings = remember(uiState.language) { OnlineStrings.forLang(uiState.language) }
    val user = uiState.authUser
    val profile = uiState.userProfile

    var nickname by remember(profile?.nickname) { mutableStateOf(profile?.nickname.orEmpty()) }
    var gender by remember(profile?.gender) { mutableStateOf(profile?.gender ?: "unspecified") }
    var authType by remember(profile?.authType) { mutableStateOf(profile?.authType ?: "account") }
    var ageVerified by remember(profile?.ageVerified) { mutableStateOf(profile?.ageVerified ?: false) }
    var rulesAccepted by remember(profile?.rulesAccepted) { mutableStateOf(profile?.rulesAccepted ?: false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val isGuestMode = authType == "guest"

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        if (uiState.statusMessage != null || uiState.errorMessage != null) {
            // Keep visible until dismissed or replaced
        }
    }

    val expiryLabel = remember(profile?.expiresAt) {
        profile?.expiresAt?.toDate()?.let { d ->
            SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(d)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("online_setup_back_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                    )
                }
                Text(
                    text = strings.setupTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (uiState.isAdmin) {
                    IconButton(
                        onClick = { onOpenStep(OnlineScreenStep.ADMIN) },
                        modifier = Modifier.testTag("online_setup_admin_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = strings.adminPanel,
                            tint = BrandTeal,
                        )
                    }
                }
            }

            // Error / Status Banner
            uiState.errorMessage?.let { msg ->
                Surface(
                    color = CrimsonError.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(msg, color = CrimsonError, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearMessages) { Text("OK") }
                    }
                }
            }
            uiState.statusMessage?.let { msg ->
                Surface(
                    color = BrandTeal.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(msg, color = BrandTeal, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearMessages) { Text("OK") }
                    }
                }
            }

            // Auth Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (user == null) {
                        Text(
                            text = if (uiState.language == OnlineLanguage.BN) {
                                "চ্যাট, বন্ধু ও হিস্ট্রি চালু করতে Google দিয়ে সাইন-ইন করুন।"
                            } else {
                                "Sign in with Google to start chatting, add friends, and save history."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = onSignInGoogle,
                            enabled = !uiState.isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("online_google_signin_btn"),
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.signInGoogle, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.signedInAs, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(user.email ?: user.displayName ?: "Account", fontWeight = FontWeight.SemiBold)
                                if (profile != null) {
                                    Text(
                                        text = "${profile.anonymousAlias}${if (expiryLabel != null && !uiState.isAdmin) " • Expires $expiryLabel" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            TextButton(
                                onClick = onSignOut,
                                modifier = Modifier.testTag("online_signout_btn"),
                            ) {
                                Text(strings.signOut)
                            }
                        }

                        if (!uiState.isAdmin) {
                            Text(
                                text = strings.expiryNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (user != null) {
                // Expired warning
                if (uiState.isAccountExpired) {
                    Surface(
                        color = AmberSoft,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (uiState.language == OnlineLanguage.BN) "আপনার ৭ দিনের মেয়াদ শেষ হয়েছে।" else "Your 7-day account period has expired.",
                                color = AmberWarning,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = onRenewAccount,
                                modifier = Modifier.testTag("online_renew_expired_btn"),
                            ) {
                                Text(strings.renewAccount)
                            }
                        }
                    }
                }

                // Chat Mode: Guest (No History) vs Account (Friends & History)
                Text(
                    text = if (uiState.language == OnlineLanguage.BN) "চ্যাট মোড" else "Chat Mode",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = authType == "guest",
                        onClick = { authType = "guest" },
                        label = {
                            Text(
                                text = if (uiState.language == OnlineLanguage.BN) "গেস্ট (হিস্ট্রি নেই)" else "Guest (No History)",
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("online_mode_guest_chip"),
                    )
                    FilterChip(
                        selected = authType == "account",
                        onClick = { authType = "account" },
                        label = {
                            Text(
                                text = if (uiState.language == OnlineLanguage.BN) "একাউন্ট (বন্ধু ও হিস্ট্রি)" else "Account (Friends)",
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("online_mode_account_chip"),
                    )
                }
                if (isGuestMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = if (uiState.language == OnlineLanguage.BN) {
                                    "গেস্ট মোডে কোনো চ্যাট হিস্ট্রি সেভ হবে না। বন্ধু ও হিস্ট্রি পেতে একাউন্ট মোড বেছে নিন।"
                                } else {
                                    "Guest mode saves no chat history. Switch to Account mode to unlock Friends, Directory & History."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                // Social Shortcuts (locked in Guest mode)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOpenStep(OnlineScreenStep.DIRECTORY) },
                        enabled = !isGuestMode && profile?.authType != "guest",
                        modifier = Modifier.weight(1f).testTag("online_open_directory_btn"),
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.directory, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onOpenStep(OnlineScreenStep.FRIENDS) },
                        enabled = !isGuestMode && profile?.authType != "guest",
                        modifier = Modifier.weight(1f).testTag("online_open_friends_btn"),
                    ) {
                        Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.friends, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOpenStep(OnlineScreenStep.REQUESTS) },
                        enabled = !isGuestMode && profile?.authType != "guest",
                        modifier = Modifier.weight(1f).testTag("online_open_requests_btn"),
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.requests, maxLines = 1)
                        if (!isGuestMode && uiState.friendRequests.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Badge { Text("${uiState.friendRequests.size}") }
                        }
                    }
                    OutlinedButton(
                        onClick = { onOpenStep(OnlineScreenStep.HISTORY) },
                        enabled = !isGuestMode && profile?.authType != "guest",
                        modifier = Modifier.weight(1f).testTag("online_open_history_btn"),
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.history, maxLines = 1)
                    }
                }

                // Nickname
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { if (it.length <= 24) nickname = it },
                    label = { Text(strings.nicknameHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("online_nickname_input"),
                )

                // Gender chips
                Text(strings.genderLabel, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "male" to strings.genderMale,
                        "female" to strings.genderFemale,
                        "unspecified" to strings.genderUnspecified,
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = gender == value,
                            onClick = { gender = value },
                            label = { Text(label) },
                            modifier = Modifier.testTag("online_gender_$value"),
                        )
                    }
                }

                // 18+ and rules checkboxes
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(
                        checked = ageVerified,
                        onCheckedChange = { ageVerified = it },
                        modifier = Modifier.testTag("online_age_checkbox"),
                    )
                    Text(strings.ageConfirm, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(
                        checked = rulesAccepted,
                        onCheckedChange = { rulesAccepted = it },
                        modifier = Modifier.testTag("online_rules_checkbox"),
                    )
                    Text(strings.rulesConfirm, style = MaterialTheme.typography.bodySmall)
                }

                // Start / Searching CTA
                if (uiState.isSearching) {
                    Surface(
                        color = BrandTeal.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp, color = BrandTeal)
                            Text(strings.searchingPartner, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            TextButton(
                                onClick = onCancelSearch,
                                modifier = Modifier.testTag("online_cancel_search_btn"),
                            ) {
                                Text(strings.cancelSearch, color = CrimsonError)
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = { onSaveAndSearch(nickname, gender, authType) },
                        enabled = ageVerified && rulesAccepted && !uiState.isLoading && !uiState.isAccountExpired,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("online_start_chat_btn"),
                    ) {
                        Text(strings.startChat, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }

                // Account maintenance buttons
                if (!uiState.isAdmin && profile != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRenewAccount,
                            modifier = Modifier.weight(1f).testTag("online_renew_btn"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.renewAccount, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                            modifier = Modifier.weight(1f).testTag("online_delete_account_btn"),
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.deleteAccount, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(strings.deleteAccount, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (uiState.language == OnlineLanguage.BN) {
                        "আপনার প্রোফাইল, পাবলিক ডিরেক্টরি, হিস্ট্রি ও ডিভাইসের চ্যাট ট্রান্সক্রিপ্ট স্থায়ীভাবে মুছে যাবে। আপনি কি নিশ্চিত?"
                    } else {
                        "This permanently deletes your profile, directory listing, history summaries, and on-device transcripts after Google re-authentication."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                    modifier = Modifier.testTag("online_confirm_delete_btn"),
                ) {
                    Text(strings.deleteAccount, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(strings.cancelSearch) }
            },
        )
    }
}
