package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BroadcastNotification
import com.example.model.StudyMaterial
import com.example.model.UiState
import com.example.model.UserNotification
import com.example.model.UserProfile
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.LoadingScreenBox
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.BlueCanvasWhite
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.viewmodel.CommFeedbackState

/**
 * Student Notification Center Screen — Real-time inbox with read tracking & deep-link navigation.
 */
@Composable
fun StudentNotificationCenterScreen(
    notificationsState: UiState<List<UserNotification>>,
    unreadCount: Int,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: (List<UserNotification>) -> Unit,
    onOpenDestination: (destinationType: String, destinationId: String) -> Unit,
    onBack: () -> Unit
) {
    val notifications = (notificationsState as? UiState.Success)?.data.orEmpty()

    Scaffold(
        containerColor = BlueCanvasWhite,
        topBar = {
            EduTopAppBar(
                title = "Notifications",
                subtitle = if (unreadCount > 0) "$unreadCount unread alert(s)" else "All caught up",
                onBack = onBack,
                actions = {
                    if (unreadCount > 0) {
                        TextButton(
                            onClick = { onMarkAllRead(notifications) },
                            modifier = Modifier.testTag("student_mark_all_read_button")
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Mark All Read")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        when (notificationsState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize().padding(innerPadding)) {
                LoadingScreenBox("Loading notifications…")
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(innerPadding).padding(20.dp)) {
                EmptyAcademicState(
                    icon = Icons.Default.Notifications,
                    title = "Unable to Load Notifications",
                    description = notificationsState.message
                )
            }
            is UiState.Success -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (notifications.isEmpty()) {
                        item(key = "empty_student_notifs") {
                            EmptyAcademicState(
                                icon = Icons.Default.Notifications,
                                title = "No Notifications Yet",
                                description = "Official EDUSANGAM announcements, newly published BA/B.Sc. study PDFs, and payment confirmations will appear here."
                            )
                        }
                    } else {
                        itemsIndexed(notifications, key = { idx, item -> "snotif_${idx}_${item.id}" }) { _, notif ->
                            val hasDestination = notif.destinationType != "NONE" && notif.destinationType.isNotBlank()
                            Card(
                                onClick = {
                                    if (!notif.read) onMarkRead(notif.id)
                                    if (hasDestination) {
                                        onOpenDestination(notif.destinationType, notif.destinationId)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("student_notif_${notif.id}"),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (!notif.read) IceBlueMist else PureWhite
                                ),
                                border = BorderStroke(
                                    width = if (!notif.read) 1.5.dp else 1.dp,
                                    color = if (!notif.read) RoyalBluePrimary else BlueBorderSoft
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (!notif.read) RoyalBluePrimary else SkyBlueLight),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (!notif.read) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                                                contentDescription = null,
                                                tint = if (!notif.read) PureWhite else RoyalBluePrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = notif.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = NavyDeep,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = formatTimestamp(notif.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SlateTextSecondary
                                            )
                                        }
                                        if (!notif.read) {
                                            StatusPill("NEW", RoyalBluePrimary, PureWhite)
                                        }
                                    }

                                    Text(
                                        text = notif.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = NavyDeep.copy(alpha = 0.92f)
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (hasDestination) {
                                            StatusPill(
                                                text = notif.destinationLabel.ifBlank { "Open ${notif.destinationType}" },
                                                containerColor = GoldContainerLight,
                                                contentColor = NavyDeep,
                                                icon = Icons.AutoMirrored.Filled.OpenInNew
                                            )
                                        } else {
                                            Spacer(Modifier.width(1.dp))
                                        }
                                        if (!notif.read) {
                                            TextButton(onClick = { onMarkRead(notif.id) }) {
                                                Text("Mark Read")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Admin Broadcast Notification Management Screen.
 * Supports:
 * 1. SEND TO ALL USERS
 * 2. Selected Individual Users (searchable picker)
 * 3. Selected Group of Users (BA / B.Sc.)
 * Optional Destination Link (PDF / Course / Page / Announcement)
 * Full Sent Broadcast History with Archive & Delete controls.
 */
@Composable
fun AdminBroadcastNotificationsScreen(
    isSuperAdmin: Boolean,
    allUsers: List<UserProfile>,
    materials: List<StudyMaterial>,
    historyState: UiState<List<BroadcastNotification>>,
    feedback: CommFeedbackState,
    cloudFunctionsBaseUrl: String,
    onSendBroadcast: (
        title: String,
        message: String,
        audienceType: String,
        targetUids: List<String>,
        targetGroup: String,
        destinationType: String,
        destinationId: String,
        destinationLabel: String
    ) -> Unit,
    onToggleArchive: (notificationId: String, archived: Boolean) -> Unit,
    onDeleteBroadcast: (notificationId: String) -> Unit,
    onDismissFeedback: () -> Unit,
    onBack: () -> Unit
) {
    if (!isSuperAdmin) {
        Scaffold(topBar = { EduTopAppBar("Restricted Area", onBack = onBack) }) { p ->
            Box(Modifier.fillMaxSize().padding(p).padding(20.dp), contentAlignment = Alignment.Center) {
                EmptyAcademicState(
                    icon = Icons.Default.Campaign,
                    title = "Admin Authorization Required",
                    description = "Only authorized EDUSANGAM administrators can send broadcast notifications."
                )
            }
        }
        return
    }

    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var audienceType by remember { mutableStateOf("ALL") } // ALL, INDIVIDUAL, GROUP
    var selectedGroup by remember { mutableStateOf("BA") } // BA, B.Sc.
    var selectedUids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var userSearch by remember { mutableStateOf("") }

    // Destination Link configuration
    var destinationType by remember { mutableStateOf("NONE") } // NONE, PDF, COURSE, PAGE, ANNOUNCEMENT
    var selectedPdfId by remember { mutableStateOf(materials.firstOrNull()?.id.orEmpty()) }
    var selectedCourseTarget by remember { mutableStateOf("BA") } // BA, BSC, PYQ
    var selectedPageTarget by remember { mutableStateOf("MY_PURCHASES") } // MY_PURCHASES, LIVE_CHAT, HOME

    var showArchived by remember { mutableStateOf(false) }
    var showConfirmSendDialog by remember { mutableStateOf(false) }
    var deletingNotification by remember { mutableStateOf<BroadcastNotification?>(null) }

    val activeUsers = remember(allUsers) { allUsers.filter { it.accountStatus != "suspended" } }
    val filteredUsers = remember(activeUsers, userSearch) {
        val q = userSearch.trim().lowercase()
        if (q.isEmpty()) activeUsers
        else activeUsers.filter { u ->
            u.fullName.lowercase().contains(q) ||
                u.email.lowercase().contains(q) ||
                u.id.lowercase().contains(q)
        }
    }

    val resolvedTargetCount = remember(audienceType, selectedGroup, selectedUids, activeUsers) {
        when (audienceType) {
            "ALL" -> activeUsers.size
            "INDIVIDUAL" -> selectedUids.size
            "GROUP" -> activeUsers.count { it.programmePref.contains(selectedGroup, ignoreCase = true) }
            else -> 0
        }
    }

    val (resolvedDestId, resolvedDestLabel) = remember(destinationType, selectedPdfId, selectedCourseTarget, selectedPageTarget, materials) {
        when (destinationType) {
            "PDF" -> {
                val mat = materials.firstOrNull { it.id == selectedPdfId }
                (mat?.id.orEmpty()) to ("Open PDF: ${mat?.title ?: "Material"}")
            }
            "COURSE" -> when (selectedCourseTarget) {
                "BA" -> "BA" to "Open BA Programme"
                "BSC" -> "BSC" to "Open B.Sc. Programme"
                else -> "PYQ" to "Open Free PYQs"
            }
            "PAGE" -> when (selectedPageTarget) {
                "MY_PURCHASES" -> "MY_PURCHASES" to "Open My Purchases"
                "LIVE_CHAT" -> "LIVE_CHAT" to "Open Live Support Chat"
                else -> "HOME" to "Open Home Dashboard"
            }
            "ANNOUNCEMENT" -> "ANNOUNCEMENT" to "Official Announcement"
            else -> "" to ""
        }
    }

    val canSend = !feedback.isBusy &&
        title.trim().length >= 2 &&
        message.trim().length >= 2 &&
        (audienceType != "INDIVIDUAL" || selectedUids.isNotEmpty())

    if (showConfirmSendDialog) {
        val audienceSummary = when (audienceType) {
            "ALL" -> "ALL registered users ($resolvedTargetCount user(s))"
            "GROUP" -> "$selectedGroup group ($resolvedTargetCount matching user(s))"
            else -> "${selectedUids.size} selected user(s)"
        }
        AlertDialog(
            onDismissRequest = { showConfirmSendDialog = false },
            title = { Text("Confirm Broadcast Notification") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Send this notification to $audienceSummary?", fontWeight = FontWeight.SemiBold)
                    Text("Title: ${title.trim()}", style = MaterialTheme.typography.bodySmall)
                    Text("Message: ${message.trim()}", style = MaterialTheme.typography.bodySmall)
                    if (destinationType != "NONE") {
                        Text("Destination: $resolvedDestLabel", style = MaterialTheme.typography.labelSmall, color = RoyalBluePrimary)
                    }
                    Text(
                        text = if (cloudFunctionsBaseUrl.isBlank()) {
                            "In-app notifications will deliver immediately to all recipients. Configure Cloud Functions URL in Payment/Gateway Settings to also dispatch FCM push alerts."
                        } else {
                            "Delivers both in-app notifications and FCM push notifications to active devices."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateTextSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmSendDialog = false
                        onSendBroadcast(
                            title.trim(),
                            message.trim(),
                            audienceType,
                            selectedUids.toList(),
                            if (audienceType == "GROUP") selectedGroup else "",
                            destinationType,
                            resolvedDestId,
                            resolvedDestLabel
                        )
                        title = ""
                        message = ""
                        selectedUids = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                ) {
                    Text("Send Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSendDialog = false }) { Text("Cancel") }
            }
        )
    }

    deletingNotification?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingNotification = null },
            title = { Text("Delete Broadcast Record?") },
            text = { Text("Remove '${target.title}' from Admin notification history?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBroadcast(target.id)
                        deletingNotification = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCrimson, contentColor = PureWhite)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingNotification = null }) { Text("Cancel") }
            }
        )
    }

    val historyList = (historyState as? UiState.Success)?.data.orEmpty()
    val filteredHistory = remember(historyList, showArchived) {
        historyList.filter { it.archived == showArchived }
    }

    Scaffold(
        containerColor = BlueCanvasWhite,
        topBar = {
            EduTopAppBar(
                title = "Broadcast Notifications",
                subtitle = "Admin Push & In-App Notification Manager",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!feedback.message.isNullOrBlank()) {
                item(key = "broadcast_feedback") {
                    Surface(
                        color = if (feedback.isError) ErrorContainerLight else SuccessContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = feedback.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (feedback.isError) ErrorCrimson else SuccessGreen,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissFeedback, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Composer Card
            item(key = "broadcast_composer") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Campaign, contentDescription = null, tint = RoyalBluePrimary)
                            Text("Create Notification", style = MaterialTheme.typography.titleMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                        }

                        OutlinedTextField(
                            value = title,
                            onValueChange = { if (it.length <= 120) title = it },
                            label = { Text("Notification Title *") },
                            placeholder = { Text("e.g., New BA 3rd Year History Notes Published!") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("admin_notif_title_input")
                        )

                        OutlinedTextField(
                            value = message,
                            onValueChange = { if (it.length <= 1500) message = it },
                            label = { Text("Notification Description / Message *") },
                            placeholder = { Text("Write clear announcement details for students…") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth().testTag("admin_notif_message_input")
                        )

                        HorizontalDivider(color = BlueBorderSoft)

                        // Audience Selection
                        Text("Select Recipients", style = MaterialTheme.typography.titleSmall, color = NavyDeep, fontWeight = FontWeight.Bold)

                        // Prominent SEND TO ALL USERS button card
                        Surface(
                            onClick = { audienceType = "ALL" },
                            shape = RoundedCornerShape(12.dp),
                            color = if (audienceType == "ALL") RoyalBluePrimary else IceBlueMist,
                            border = BorderStroke(1.dp, if (audienceType == "ALL") RoyalBlueDeep else BlueBorderSoft),
                            modifier = Modifier.fillMaxWidth().testTag("admin_audience_all_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "SEND TO ALL USERS",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (audienceType == "ALL") PureWhite else NavyDeep,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Deliver to all ${activeUsers.size} registered EDUSANGAM student(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (audienceType == "ALL") PureWhite.copy(alpha = 0.9f) else SlateTextSecondary
                                    )
                                }
                                StatusPill(
                                    text = if (audienceType == "ALL") "SELECTED" else "${activeUsers.size}",
                                    containerColor = if (audienceType == "ALL") GoldPrimary else PureWhite,
                                    contentColor = NavyDeep
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = audienceType == "GROUP",
                                onClick = { audienceType = "GROUP" },
                                label = { Text("Selected Group") },
                                modifier = Modifier.weight(1f).testTag("admin_audience_group_chip")
                            )
                            FilterChip(
                                selected = audienceType == "INDIVIDUAL",
                                onClick = { audienceType = "INDIVIDUAL" },
                                label = { Text("Individual Users (${selectedUids.size})") },
                                modifier = Modifier.weight(1f).testTag("admin_audience_individual_chip")
                            )
                        }

                        if (audienceType == "GROUP") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf("BA", "B.Sc.").forEach { group ->
                                    val count = activeUsers.count { it.programmePref.contains(group, ignoreCase = true) }
                                    FilterChip(
                                        selected = selectedGroup == group,
                                        onClick = { selectedGroup = group },
                                        label = { Text("$group Students ($count)") }
                                    )
                                }
                            }
                        }

                        if (audienceType == "INDIVIDUAL") {
                            OutlinedTextField(
                                value = userSearch,
                                onValueChange = { userSearch = it },
                                placeholder = { Text("Search student by name, email, or UID…") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Surface(
                                color = BlueCanvasWhite,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BlueBorderSoft),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    if (filteredUsers.isEmpty()) {
                                        Text("No matching registered users found.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                                    } else {
                                        filteredUsers.take(12).forEach { user ->
                                            val uid = user.id.ifBlank { user.userId }
                                            val checked = selectedUids.contains(uid)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = { isChecked ->
                                                        selectedUids = if (isChecked) selectedUids + uid else selectedUids - uid
                                                    }
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(user.fullName.ifBlank { "Student" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                    Text(user.email, style = MaterialTheme.typography.labelSmall, color = SlateTextSecondary)
                                                }
                                            }
                                        }
                                        if (filteredUsers.size > 12) {
                                            Text(
                                                "Showing first 12 users — narrow search to select more.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SlateTextSecondary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = BlueBorderSoft)

                        // Optional Destination Link
                        Text("Optional Destination Link", style = MaterialTheme.typography.titleSmall, color = NavyDeep, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "NONE" to "None",
                                "PDF" to "Specific PDF",
                                "COURSE" to "Course",
                                "PAGE" to "App Page",
                                "ANNOUNCEMENT" to "Announcement"
                            ).forEach { (type, label) ->
                                FilterChip(
                                    selected = destinationType == type,
                                    onClick = { destinationType = type },
                                    label = { Text(label) }
                                )
                            }
                        }

                        when (destinationType) {
                            "PDF" -> {
                                val selectedMat = materials.firstOrNull { it.id == selectedPdfId } ?: materials.firstOrNull()
                                if (materials.isEmpty()) {
                                    Text("No PDFs uploaded yet.", style = MaterialTheme.typography.bodySmall, color = SlateTextSecondary)
                                } else {
                                    AdminDropdownSelector(
                                        label = "Target Study PDF",
                                        items = materials,
                                        selectedItem = selectedMat,
                                        itemLabel = { "${it.title} (${if (it.isFreeAccess) "FREE" else "₹${it.priceInr}"})" },
                                        onSelect = { selectedPdfId = it.id }
                                    )
                                }
                            }
                            "COURSE" -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("BA" to "BA", "BSC" to "B.Sc.", "PYQ" to "Free PYQs").forEach { (id, lbl) ->
                                        FilterChip(
                                            selected = selectedCourseTarget == id,
                                            onClick = { selectedCourseTarget = id },
                                            label = { Text(lbl) }
                                        )
                                    }
                                }
                            }
                            "PAGE" -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        "MY_PURCHASES" to "My Purchases",
                                        "LIVE_CHAT" to "Live Chat",
                                        "HOME" to "Home"
                                    ).forEach { (id, lbl) ->
                                        FilterChip(
                                            selected = selectedPageTarget == id,
                                            onClick = { selectedPageTarget = id },
                                            label = { Text(lbl) }
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = { showConfirmSendDialog = true },
                            enabled = canSend,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("admin_send_broadcast_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (feedback.isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (audienceType == "ALL") {
                                        "SEND TO ALL USERS ($resolvedTargetCount)"
                                    } else {
                                        "Send Notification ($resolvedTargetCount Recipient(s))"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Broadcast History Header + Active/Archived Filter
            item(key = "broadcast_history_header") {
                SectionHeader(
                    title = "Sent Notification History (${filteredHistory.size})",
                    subtitle = "Archive or delete past broadcasts"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showArchived,
                        onClick = { showArchived = false },
                        label = { Text("Active (${historyList.count { !it.archived }})") }
                    )
                    FilterChip(
                        selected = showArchived,
                        onClick = { showArchived = true },
                        label = { Text("Archived (${historyList.count { it.archived }})") }
                    )
                }
            }

            if (filteredHistory.isEmpty()) {
                item(key = "broadcast_history_empty") {
                    EmptyAcademicState(
                        icon = Icons.Default.Notifications,
                        title = if (showArchived) "No Archived Notifications" else "No Broadcasts Sent Yet",
                        description = "Notifications you send to students will be logged here with recipient and push delivery stats."
                    )
                }
            } else {
                itemsIndexed(filteredHistory, key = { idx, item -> "bhist_${idx}_${item.id}" }) { _, item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, BlueBorderSoft)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = when (item.audienceType) {
                                        "ALL" -> "ALL USERS"
                                        "GROUP" -> "GROUP: ${item.targetGroup}"
                                        else -> "SELECTED (${item.targetUids.size})"
                                    },
                                    containerColor = SkyBlueLight,
                                    contentColor = RoyalBlueDeep
                                )
                                Text(
                                    text = formatTimestamp(item.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SlateTextSecondary
                                )
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = NavyDeep,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = item.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyDeep.copy(alpha = 0.85f)
                            )
                            if (item.destinationType != "NONE" && item.destinationType.isNotBlank()) {
                                Text(
                                    text = "Link: ${item.destinationLabel.ifBlank { item.destinationType }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "In-App Delivered: ${item.recipientCount} • Push Sent: ${item.pushSentCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SuccessGreen
                            )
                            HorizontalDivider(color = BlueBorderSoft)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onToggleArchive(item.id, !item.archived) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (item.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (item.archived) "Restore" else "Archive")
                                }
                                TextButton(
                                    onClick = { deletingNotification = item },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorCrimson, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete", color = ErrorCrimson)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
