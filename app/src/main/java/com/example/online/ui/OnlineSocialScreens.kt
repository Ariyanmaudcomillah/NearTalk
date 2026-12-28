package com.example.online.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.online.FriendEntryDoc
import com.example.online.FriendRequestDoc
import com.example.online.LocalTranscript
import com.example.online.OnlineHistoryDoc
import com.example.online.OnlineLanguage
import com.example.online.OnlineStrings
import com.example.online.PublicProfileDoc
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OnlineDirectoryScreen(
    language: OnlineLanguage,
    profiles: List<PublicProfileDoc>,
    onBack: () -> Unit,
    onAddFriend: (PublicProfileDoc) -> Unit,
    onReport: (PublicProfileDoc) -> Unit,
    onBlock: (PublicProfileDoc) -> Unit,
) {
    val strings = remember(language) { OnlineStrings.forLang(language) }
    SocialScaffold(title = strings.directory, onBack = onBack) {
        if (profiles.isEmpty()) {
            EmptySocialNotice("No active directory profiles right now.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(profiles, key = { it.userId }) { p ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth().testTag("directory_item_${p.userId}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.displayName, fontWeight = FontWeight.Bold)
                                Text(p.gender.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onAddFriend(p) }) {
                                Icon(Icons.Rounded.PersonAdd, contentDescription = strings.addFriend, tint = BrandTeal)
                            }
                            IconButton(onClick = { onReport(p) }) {
                                Icon(Icons.Rounded.Flag, contentDescription = strings.report)
                            }
                            IconButton(onClick = { onBlock(p) }) {
                                Icon(Icons.Rounded.Block, contentDescription = strings.block, tint = CrimsonError)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnlineFriendRequestsScreen(
    language: OnlineLanguage,
    requests: List<FriendRequestDoc>,
    onBack: () -> Unit,
    onRespond: (FriendRequestDoc, Boolean) -> Unit,
) {
    val strings = remember(language) { OnlineStrings.forLang(language) }
    SocialScaffold(title = strings.requests, onBack = onBack) {
        if (requests.isEmpty()) {
            EmptySocialNotice("No pending friend requests.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(requests, key = { it.requestId }) { req ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.fromName, fontWeight = FontWeight.Bold)
                                Text(req.fromGender, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRespond(req, true) }) {
                                Icon(Icons.Rounded.Check, contentDescription = "Accept", tint = EmeraldSuccess)
                            }
                            IconButton(onClick = { onRespond(req, false) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Decline", tint = CrimsonError)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnlineFriendsScreen(
    language: OnlineLanguage,
    friends: List<FriendEntryDoc>,
    onBack: () -> Unit,
    onOpenDirectChat: (FriendEntryDoc) -> Unit,
) {
    val strings = remember(language) { OnlineStrings.forLang(language) }
    SocialScaffold(title = strings.friends, onBack = onBack) {
        if (friends.isEmpty()) {
            EmptySocialNotice("No saved friends yet. Add friends from Directory or Chat.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(friends, key = { it.friendUid }) { f ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.displayName, fontWeight = FontWeight.Bold)
                                Text(f.gender, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = { onOpenDirectChat(f) },
                                colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                                modifier = Modifier.testTag("friend_chat_${f.friendUid}"),
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Chat & Call")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnlineHistoryScreen(
    language: OnlineLanguage,
    historyItems: List<OnlineHistoryDoc>,
    selectedTranscript: LocalTranscript?,
    onBack: () -> Unit,
    onOpenTranscript: (String) -> Unit,
    onCloseTranscript: () -> Unit,
) {
    val strings = remember(language) { OnlineStrings.forLang(language) }
    SocialScaffold(title = strings.history, onBack = onBack) {
        if (historyItems.isEmpty()) {
            EmptySocialNotice("No past chat summaries yet.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(historyItems, key = { it.historyId }) { item ->
                    val dateText = item.endedAt?.toDate()?.let {
                        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(it)
                    }.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTranscript(item.chatId) }
                            .testTag("history_item_${item.historyId}"),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.partnerAlias, fontWeight = FontWeight.Bold)
                                Text(dateText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (item.lastSnippet.isNotBlank()) {
                                Text(item.lastSnippet, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                            Text(
                                "${item.messageCount} msgs • ${item.durationSec}s (transcript stored privately on device)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    selectedTranscript?.let { tr ->
        AlertDialog(
            onDismissRequest = onCloseTranscript,
            title = { Text(tr.partnerAlias, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tr.messages.isEmpty()) {
                        item { Text("No on-device transcript stored for this session.") }
                    } else {
                        items(tr.messages) { msg ->
                            val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timeMs))
                            Text(
                                text = "[${time}] ${msg.senderAlias}: ${msg.text}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseTranscript) { Text("Close") }
            },
        )
    }
}

@Composable
private fun SocialScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("online_social_back_btn")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun EmptySocialNotice(message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
