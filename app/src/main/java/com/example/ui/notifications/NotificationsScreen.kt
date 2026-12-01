package com.example.ui.notifications

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.AppNotificationEntity
import com.example.data.local.NotificationCategory
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderPriority
import com.example.data.local.ReminderRepeat
import com.example.data.local.ReminderStatus
import com.example.domain.util.Formatters
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernPillChip
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    viewModel: NotificationsViewModel,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onCreateReminder: () -> Unit,
    onOpenReminderDetail: (Long) -> Unit,
    onNotificationClick: (AppNotificationEntity) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showClearAllDialog by remember { mutableStateOf(false) }
    var hasPostPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val grantedMsg = stringResource(R.string.notif_permission_granted)
    val deniedMsg = stringResource(R.string.notif_permission_denied)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPostPermission = granted
        onShowMessage(if (granted) grantedMsg else deniedMsg)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.nav_notifications),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.unreadCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = if (state.unreadCount > 99) "99+" else state.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("notifications_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.refreshAlertsNow(onShowMessage) },
                        enabled = !state.isRefreshing,
                        modifier = Modifier.testTag("refresh_alerts_button")
                    ) {
                        if (state.isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.action_sync))
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open_notification_settings_button")
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.notif_settings_title))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateReminder,
                icon = { Icon(Icons.Filled.AddAlert, contentDescription = null) },
                text = {
                    Text(
                        text = stringResource(R.string.notif_new_reminder),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("create_reminder_fab")
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (!state.isLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Android 13+ POST_NOTIFICATIONS Permission Prompt Banner
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPostPermission) {
                item(key = "permission_banner") {
                    NotificationPermissionBanner(
                        onRequestPermission = {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    )
                }
            }

            // Master Disabled Banner
            if (!state.settings.masterEnabled) {
                item(key = "muted_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.notif_paused_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onOpenSettings,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.nav_settings),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            // Tab Switcher: All | Unread | Reminders
            item(key = "tabs") {
                val allLabel = stringResource(R.string.notif_tab_all, state.allNotifications.size)
                val unreadLabel = stringResource(R.string.notif_tab_unread, state.unreadCount)
                val remindersLabel = stringResource(
                    R.string.notif_tab_reminders,
                    state.reminders.count { it.status == ReminderStatus.ACTIVE }
                )
                ModernSegmentedControl(
                    items = NotificationsTab.entries,
                    selectedItem = state.selectedTab,
                    itemLabel = { tab ->
                        when (tab) {
                            NotificationsTab.ALL -> allLabel
                            NotificationsTab.UNREAD -> unreadLabel
                            NotificationsTab.REMINDERS -> remindersLabel
                        }
                    },
                    onItemSelected = viewModel::selectTab,
                    itemTestTag = { "notif_tab_${it.name.lowercase()}" }
                )
            }

            // Category Filter Chips & Bulk Actions for Notification Feed Tabs
            if (state.selectedTab != NotificationsTab.REMINDERS) {
                item(key = "category_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            ModernPillChip(
                                label = stringResource(R.string.notif_all_types),
                                selected = state.selectedCategory == null,
                                onClick = { viewModel.selectCategory(null) },
                                modifier = Modifier.testTag("filter_cat_all")
                            )
                        }
                        items(NotificationCategory.all, key = { it }) { cat ->
                            ModernPillChip(
                                label = localizedNotificationCategoryLabel(cat),
                                selected = state.selectedCategory == cat,
                                onClick = {
                                    viewModel.selectCategory(if (state.selectedCategory == cat) null else cat)
                                },
                                leadingIcon = notificationCategoryIcon(cat),
                                modifier = Modifier.testTag("filter_cat_${cat.lowercase()}")
                            )
                        }
                    }
                }

                if (state.allNotifications.isNotEmpty()) {
                    item(key = "bulk_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.markAllAsRead(onShowMessage) },
                                enabled = state.unreadCount > 0,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag("mark_all_read_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DoneAll,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.notif_mark_all_read),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = { showClearAllDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag("clear_all_notifications_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.notif_clear_all),
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (state.filteredNotifications.isEmpty()) {
                    item(key = "empty_notifications") {
                        EmptyStateCard(
                            title = if (state.selectedTab == NotificationsTab.UNREAD) {
                                stringResource(R.string.notif_empty_unread_title)
                            } else {
                                stringResource(R.string.notif_empty_all_title)
                            },
                            body = if (state.selectedTab == NotificationsTab.UNREAD) {
                                stringResource(R.string.notif_empty_unread_body)
                            } else {
                                stringResource(R.string.notif_empty_all_body)
                            },
                            showIllustration = false,
                            actionLabel = stringResource(R.string.notif_create_reminder),
                            actionTestTag = "empty_create_reminder_button",
                            onAction = onCreateReminder
                        )
                    }
                } else {
                    items(state.filteredNotifications, key = { "notif_${it.id}" }) { item ->
                        NotificationItemCard(
                            notification = item,
                            onClick = {
                                if (!item.isRead) {
                                    viewModel.markAsRead(item.id)
                                }
                                onNotificationClick(item)
                            },
                            onMarkRead = { viewModel.markAsRead(item.id) },
                            onDelete = { viewModel.deleteNotification(item.id, onShowMessage) }
                        )
                    }
                }
            } else {
                // REMINDERS TAB
                if (state.reminders.isEmpty()) {
                    item(key = "empty_reminders") {
                        EmptyStateCard(
                            title = stringResource(R.string.notif_empty_reminders_title),
                            body = stringResource(R.string.notif_empty_reminders_body),
                            showIllustration = false,
                            actionLabel = stringResource(R.string.notif_create_reminder),
                            actionTestTag = "empty_reminders_create_button",
                            onAction = onCreateReminder
                        )
                    }
                } else {
                    items(state.reminders, key = { "rem_${it.id}" }) { reminder ->
                        ReminderListCard(
                            reminder = reminder,
                            onClick = { onOpenReminderDetail(reminder.id) },
                            onToggle = { enabled ->
                                viewModel.toggleReminder(reminder.id, enabled) { result ->
                                    result.onFailure { err ->
                                        onShowMessage(err.message ?: "Could not update reminder")
                                    }
                                }
                            },
                            onQuickComplete = {
                                viewModel.completeReminder(reminder.id) { result ->
                                    result.onSuccess { updated ->
                                        val msg = if (updated.status == ReminderStatus.COMPLETED) {
                                            "Reminder marked completed"
                                        } else {
                                            "Occurrence completed · Next: ${Formatters.formatDateTime(updated.scheduledAtMillis)}"
                                        }
                                        onShowMessage(msg)
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: "Could not complete reminder")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showClearAllDialog) {
        ConfirmActionDialog(
            title = stringResource(R.string.notif_clear_all_title),
            message = stringResource(R.string.notif_clear_all_msg),
            confirmLabel = stringResource(R.string.notif_clear_all),
            isDestructive = true,
            onConfirm = {
                showClearAllDialog = false
                viewModel.clearAllNotifications(onShowMessage)
            },
            onDismiss = { showClearAllDialog = false }
        )
    }
}

@Composable
private fun NotificationPermissionBanner(
    onRequestPermission: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notification_permission_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.notif_permission_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.notif_permission_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onRequestPermission,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("grant_notification_permission_button")
            ) {
                Text(
                    text = stringResource(R.string.action_allow),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NotificationItemCard(
    notification: AppNotificationEntity,
    onClick: () -> Unit,
    onMarkRead: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = notificationCategoryColor(notification.category)
    val cardBg = if (notification.isRead) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        accent.copy(alpha = 0.06f)
    }
    val borderColor = if (notification.isRead) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    } else {
        accent.copy(alpha = 0.38f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("notification_card_${notification.id}"),
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (notification.isRead) 0.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = notificationCategoryIcon(notification.category),
                    contentDescription = NotificationCategory.label(notification.category),
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!notification.isRead) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                    Text(
                        text = notification.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (notification.isRead) FontWeight.SemiBold else FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val context = LocalContext.current
                    Text(
                        text = Formatters.formatRelativeTime(context, notification.createdAtMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Text(
                    text = notification.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.13f)
                        ) {
                            Text(
                                text = localizedNotificationCategoryLabel(notification.category),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (notification.projectName.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = notification.projectName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!notification.isRead) {
                            IconButton(
                                onClick = onMarkRead,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("mark_read_${notification.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Mark as read",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("delete_notification_${notification.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete notification",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderListCard(
    reminder: ReminderEntity,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onQuickComplete: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val priorityColor = reminderPriorityColor(reminder.priority)
    val isCompleted = reminder.status == ReminderStatus.COMPLETED
    val isCancelled = reminder.status == ReminderStatus.CANCELLED
    val isActive = reminder.status == ReminderStatus.ACTIVE

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("reminder_card_${reminder.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (isActive && reminder.isEnabled) {
                priorityColor.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            }
        ),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isCompleted) semantic.paid.copy(alpha = 0.14f)
                            else priorityColor.copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isCompleted) Icons.Filled.CheckCircle else Icons.Filled.Alarm,
                        contentDescription = null,
                        tint = if (isCompleted) semantic.paid else priorityColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = Formatters.formatDateTime(reminder.effectiveTriggerMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isActive) {
                    Switch(
                        checked = reminder.isEnabled,
                        onCheckedChange = onToggle,
                        modifier = Modifier.testTag("toggle_reminder_${reminder.id}")
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isCompleted) semantic.paidContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = localizedReminderStatusLabel(reminder.status),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCompleted) semantic.paid else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (reminder.description.isNotBlank()) {
                Text(
                    text = reminder.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = priorityColor.copy(alpha = 0.13f)
                    ) {
                        Text(
                            text = localizedReminderPriorityLabel(reminder.priority),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = priorityColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (reminder.repeatType != ReminderRepeat.NONE) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Repeat,
                                    contentDescription = null,
                                    modifier = Modifier.size(11.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = localizedReminderRepeatLabel(reminder.repeatType, reminder.customRepeatDays),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (reminder.snoozedUntilMillis != null && isActive) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = semantic.partialContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Snooze,
                                    contentDescription = null,
                                    modifier = Modifier.size(11.dp),
                                    tint = semantic.partial
                                )
                                Text(
                                    text = stringResource(R.string.reminder_snoozed),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantic.partial,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (reminder.projectName.isNotBlank() && !isCancelled) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = reminder.projectName,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (isActive) {
                    TextButton(
                        onClick = onQuickComplete,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("complete_reminder_${reminder.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.action_done),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun localizedNotificationCategoryLabel(category: String): String = when (category) {
    NotificationCategory.PAYMENT -> stringResource(R.string.notif_cat_payment)
    NotificationCategory.LABOUR -> stringResource(R.string.notif_cat_labour)
    NotificationCategory.STOCK -> stringResource(R.string.notif_cat_stock)
    NotificationCategory.BUDGET -> stringResource(R.string.notif_cat_budget)
    NotificationCategory.DEADLINE -> stringResource(R.string.notif_cat_deadline)
    NotificationCategory.CUSTOM -> stringResource(R.string.notif_cat_custom)
    else -> NotificationCategory.label(category)
}

@Composable
fun localizedReminderPriorityLabel(priority: String): String = when (priority) {
    ReminderPriority.LOW -> stringResource(R.string.reminder_priority_low)
    ReminderPriority.HIGH -> stringResource(R.string.reminder_priority_high)
    else -> stringResource(R.string.reminder_priority_medium)
}

@Composable
fun localizedReminderStatusLabel(status: String): String = when (status) {
    ReminderStatus.COMPLETED -> stringResource(R.string.reminder_status_completed)
    ReminderStatus.CANCELLED -> stringResource(R.string.reminder_status_cancelled)
    else -> stringResource(R.string.reminder_status_active)
}

@Composable
fun localizedReminderRepeatLabel(repeatType: String, customDays: Int): String = when (repeatType) {
    ReminderRepeat.DAILY -> stringResource(R.string.reminder_repeat_daily)
    ReminderRepeat.WEEKLY -> stringResource(R.string.reminder_repeat_weekly)
    ReminderRepeat.MONTHLY -> stringResource(R.string.reminder_repeat_monthly)
    ReminderRepeat.CUSTOM_DAYS -> stringResource(R.string.reminder_repeat_custom, customDays.coerceAtLeast(1))
    else -> stringResource(R.string.reminder_repeat_none)
}

fun notificationCategoryIcon(category: String): ImageVector = when (category) {
    NotificationCategory.PAYMENT -> Icons.Filled.Payments
    NotificationCategory.LABOUR -> Icons.Filled.Engineering
    NotificationCategory.STOCK -> Icons.Filled.Inventory2
    NotificationCategory.BUDGET -> Icons.Filled.AccountBalanceWallet
    NotificationCategory.DEADLINE -> Icons.Filled.Event
    NotificationCategory.CUSTOM -> Icons.Filled.Alarm
    else -> Icons.Filled.NotificationsActive
}

@Composable
fun notificationCategoryColor(category: String): Color {
    val semantic = LocalSemanticColors.current
    return when (category) {
        NotificationCategory.PAYMENT -> semantic.unpaid
        NotificationCategory.LABOUR -> Color(0xFF2563EB)
        NotificationCategory.STOCK -> semantic.partial
        NotificationCategory.BUDGET -> MaterialTheme.colorScheme.primary
        NotificationCategory.DEADLINE -> Color(0xFF7C3AED)
        NotificationCategory.CUSTOM -> semantic.paid
        else -> MaterialTheme.colorScheme.primary
    }
}

@Composable
fun reminderPriorityColor(priority: String): Color {
    val semantic = LocalSemanticColors.current
    return when (priority) {
        ReminderPriority.HIGH -> semantic.unpaid
        ReminderPriority.MEDIUM -> semantic.partial
        else -> semantic.paid
    }
}
