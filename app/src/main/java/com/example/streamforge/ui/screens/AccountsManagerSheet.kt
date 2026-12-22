package com.example.streamforge.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.streamforge.auth.ScreenPrivacyGuard
import com.example.streamforge.model.AccountProvider
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.ui.components.StatusPill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsManagerSheet(
    accounts: List<AuthAccount>,
    activeAccount: AuthAccount?,
    isClientIdConfigured: Boolean,
    onDismiss: () -> Unit,
    onAddGoogleAccount: () -> Unit,
    onAddWebYouTubeAccount: (name: String, email: String) -> Unit,
    onAddLocalProfile: (name: String, email: String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onSignOutAll: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activity = LocalContext.current as? Activity

    // Prevent screenshots and screen recording while viewing or editing accounts
    DisposableEffect(activity) {
        ScreenPrivacyGuard.acquire(activity)
        onDispose {
            ScreenPrivacyGuard.release(activity)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Accounts & Profiles",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = "Switch between multiple YouTube & Google sessions with isolated encrypted cookies.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Protected with Android Keystore encryption. Cloud backup, screenshots, and token previews are disabled.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            AccountsManagerContent(
                accounts = accounts,
                activeAccount = activeAccount,
                isClientIdConfigured = isClientIdConfigured,
                onAddGoogleAccount = onAddGoogleAccount,
                onAddWebYouTubeAccount = { name, email ->
                    onAddWebYouTubeAccount(name, email)
                    onDismiss()
                },
                onAddLocalProfile = onAddLocalProfile,
                onSwitchAccount = { id ->
                    onSwitchAccount(id)
                    onDismiss()
                },
                onRemoveAccount = onRemoveAccount,
                onSignOutAll = onSignOutAll,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun AccountsManagerContent(
    accounts: List<AuthAccount>,
    activeAccount: AuthAccount?,
    isClientIdConfigured: Boolean,
    onAddGoogleAccount: () -> Unit,
    onAddWebYouTubeAccount: (name: String, email: String) -> Unit,
    onAddLocalProfile: (name: String, email: String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onSignOutAll: () -> Unit,
) {
    var showAddProfileForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (accounts.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "No accounts added yet",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Sign in with Google, open a YouTube Web Login slot, or create a local profile.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Text(
                text = "Saved Accounts (${accounts.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            accounts.forEach { acc ->
                val isCurrent = acc.id == activeAccount?.id
                val badgeLabel = when (acc.provider) {
                    AccountProvider.GOOGLE_OAUTH -> "GOOGLE"
                    AccountProvider.YOUTUBE_WEB -> "YT WEB"
                    AccountProvider.LOCAL_PROFILE -> "PROFILE"
                }
                val badgeColor = when (acc.provider) {
                    AccountProvider.GOOGLE_OAUTH -> MaterialTheme.colorScheme.tertiary
                    AccountProvider.YOUTUBE_WEB -> MaterialTheme.colorScheme.error
                    AccountProvider.LOCAL_PROFILE -> MaterialTheme.colorScheme.secondary
                }

                Surface(
                    onClick = { onSwitchAccount(acc.id) },
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_row_${acc.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (acc.photoUrl != null) {
                            AsyncImage(
                                model = acc.photoUrl,
                                contentDescription = acc.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(badgeColor.copy(alpha = 0.18f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = acc.displayName.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = badgeColor,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = acc.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                StatusPill(text = badgeLabel, color = badgeColor)
                            }
                            Text(
                                text = acc.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Active account",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(
                            onClick = { onRemoveAccount(acc.id) },
                            modifier = Modifier.testTag("account_remove_${acc.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Remove ${acc.displayName}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        // Add YouTube Web Login Session (works immediately, zero GCP config required!)
        Button(
            onClick = {
                onAddWebYouTubeAccount("YouTube #${accounts.size + 1}", "Google/YouTube web login")
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_yt_web_account_button"),
        ) {
            Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add YouTube Web Login Session")
        }

        // Native Credential Manager Google OAuth button
        FilledTonalButton(
            onClick = onAddGoogleAccount,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("google_signin_button"),
        ) {
            Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isClientIdConfigured) "Sign in with Google" else "Google OAuth (Setup Needed)")
        }

        if (!isClientIdConfigured) {
            Text(
                text = "Note: YouTube Web Login works right away with isolated per-account cookies. For native Google OAuth, set google_client_id in strings.xml.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Toggle inline quick profile creation
        OutlinedButton(
            onClick = { showAddProfileForm = !showAddProfileForm },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("toggle_add_profile_button"),
        ) {
            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (showAddProfileForm) "Hide Profile Form" else "Create Local Profile Slot")
        }

        if (showAddProfileForm) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text("Account / profile name") },
                        placeholder = { Text("e.g. Music, Work, Personal") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_profile_name_input"),
                    )
                    OutlinedTextField(
                        value = newEmail,
                        onValueChange = { newEmail = it },
                        singleLine = true,
                        label = { Text("Email label (optional)") },
                        placeholder = { Text("name@gmail.com") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_profile_email_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = {
                                onAddLocalProfile(newName, newEmail)
                                newName = ""
                                newEmail = ""
                                showAddProfileForm = false
                            },
                            enabled = newName.isNotBlank(),
                            modifier = Modifier.testTag("save_new_profile_button"),
                        ) {
                            Text("Add Profile")
                        }
                    }
                }
            }
        }

        if (accounts.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onSignOutAll,
                    modifier = Modifier.testTag("signout_all_accounts_button"),
                ) {
                    Text(
                        text = "Sign Out All Accounts",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
