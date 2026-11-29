package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.MarkChatUnread
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.example.model.AdminPresence
import com.example.model.ChatMessage
import com.example.model.SupportChatThread
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.LoadingScreenBox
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
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

private fun formatChatTime(ts: Timestamp?): String {
    val date = (ts ?: Timestamp.now()).toDate()
    return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(date)
}

/**
 * Student-side Live Chat Support Screen.
 * Clean, modern messaging UI connected via real-time Firestore listeners to EDUSANGAM Admin.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentLiveChatScreen(
    profile: UserProfile,
    adminPresence: AdminPresence,
    messagesState: UiState<List<ChatMessage>>,
    feedback: CommFeedbackState,
    onSendMessage: (String) -> Unit,
    onMarkRead: () -> Unit,
    onDismissFeedback: () -> Unit,
    onBack: () -> Unit
) {
    var messageText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeVisible = imeBottomPx > 0

    LaunchedEffect(Unit) {
        onMarkRead()
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            onMarkRead()
            listState.animateScrollToItem(messages.lastIndex)
        }
    }
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = BlueCanvasWhite,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(PureWhite)) {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(SkyBlueLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SupportAgent,
                                    contentDescription = "EDUSANGAM Support",
                                    tint = RoyalBluePrimary
                                )
                            }
                            Column {
                                Text(
                                    text = "EDUSANGAM Live Support",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (adminPresence.online) SuccessGreen else SlateTextSecondary)
                                    )
                                    Text(
                                        text = if (adminPresence.online) {
                                            "Admin Online • Live Support"
                                        } else {
                                            adminPresence.statusText.ifBlank { "Offline • Replies soon" }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (adminPresence.online) SuccessGreen else SlateTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = RoyalBlueDeep)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PureWhite)
                )
                HorizontalDivider(color = BlueBorderSoft)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {
            if (!feedback.message.isNullOrBlank() && feedback.isError) {
                Surface(color = ErrorContainerLight, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(feedback.message, style = MaterialTheme.typography.bodySmall, color = ErrorCrimson, modifier = Modifier.weight(1f))
                        IconButton(onClick = onDismissFeedback, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (messagesState) {
                    is UiState.Loading -> LoadingScreenBox("Connecting to EDUSANGAM Support…")
                    is UiState.Error -> Box(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyAcademicState(
                            icon = Icons.Default.Chat,
                            title = "Unable to Load Chat",
                            description = messagesState.message
                        )
                    }
                    is UiState.Success -> {
                        if (messages.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyAcademicState(
                                    icon = Icons.Default.SupportAgent,
                                    title = "Direct Chat with EDUSANGAM Admin",
                                    description = "Have a question about BA/B.Sc. PDFs, payments, or device access? Send a message below — your conversation history is securely saved to your account (${profile.fullName})."
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(messages, key = { idx, msg -> "smsg_${idx}_${msg.id}" }) { _, msg ->
                                    val isMine = msg.senderRole == "student"
                                    ChatMessageBubble(
                                        message = msg,
                                        isMine = isMine
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ChatComposerBar(
                value = messageText,
                onValueChange = { messageText = it },
                isBusy = feedback.isBusy,
                placeholder = "Message EDUSANGAM Admin…",
                inputTag = "student_chat_input",
                sendTag = "student_chat_send_button",
                onSend = {
                    val text = messageText.trim()
                    if (text.isNotEmpty()) {
                        messageText = ""
                        onSendMessage(text)
                    }
                }
            )
        }
    }
}

/**
 * Admin-side Live Chat Inbox Tab inside SuperAdminDashboardScreen.
 */
@Composable
fun AdminLiveChatInboxTab(
    threadsState: UiState<List<SupportChatThread>>,
    adminPresence: AdminPresence,
    totalUnreadCount: Int,
    onToggleOnline: (Boolean) -> Unit,
    onOpenThread: (SupportChatThread) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val allThreads = (threadsState as? UiState.Success)?.data.orEmpty()
    val filteredThreads = remember(allThreads, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) allThreads
        else allThreads.filter { t ->
            t.studentName.lowercase().contains(q) ||
                t.studentEmail.lowercase().contains(q) ||
                t.studentUid.lowercase().contains(q) ||
                t.lastMessage.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Admin Live Presence Toggle
        item(key = "admin_chat_presence_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (adminPresence.online) SuccessContainer.copy(alpha = 0.65f) else PureWhite
                ),
                border = BorderStroke(1.dp, if (adminPresence.online) SuccessGreen else BlueBorderSoft)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (adminPresence.online) SuccessGreen else SlateTextSecondary)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (adminPresence.online) "You Are ONLINE for Students" else "Support Status: OFFLINE",
                            style = MaterialTheme.typography.titleSmall,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Students see your real-time availability badge inside Live Chat Support.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateTextSecondary
                        )
                    }
                    Switch(
                        checked = adminPresence.online,
                        onCheckedChange = onToggleOnline,
                        colors = SwitchDefaults.colors(checkedTrackColor = SuccessGreen),
                        modifier = Modifier.testTag("admin_online_toggle")
                    )
                }
            }
        }

        // Real-Time New Message Alert Banner
        if (totalUnreadCount > 0) {
            item(key = "admin_chat_unread_alert") {
                Surface(
                    color = GoldContainerLight,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GoldPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.MarkChatUnread, contentDescription = null, tint = GoldDark)
                        Text(
                            text = "$totalUnreadCount unread student message(s) waiting for your reply.",
                            style = MaterialTheme.typography.labelLarge,
                            color = NavyDeep,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Search Bar by Student Name, Email, or UID
        item(key = "admin_chat_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search by student name, email, or UID…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_chat_search_input")
            )
        }

        when (threadsState) {
            is UiState.Loading -> item(key = "admin_chat_loading") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = RoyalBluePrimary)
                }
            }
            is UiState.Error -> item(key = "admin_chat_error") {
                EmptyAcademicState(
                    icon = Icons.Default.Chat,
                    title = "Unable to Load Conversations",
                    description = threadsState.message
                )
            }
            is UiState.Success -> {
                if (filteredThreads.isEmpty()) {
                    item(key = "admin_chat_empty") {
                        EmptyAcademicState(
                            icon = Icons.Default.SupportAgent,
                            title = if (searchQuery.isBlank()) "No Student Support Chats Yet" else "No Matching Conversations",
                            description = if (searchQuery.isBlank()) {
                                "When students contact EDUSANGAM through the floating Live Chat Support button, their conversations will appear here in real time."
                            } else {
                                "Try searching with a different student name, email, or UID."
                            }
                        )
                    }
                } else {
                    itemsIndexed(filteredThreads, key = { idx, t -> "chat_${idx}_${t.id.ifBlank { t.studentUid }}" }) { _, thread ->
                        val hasUnread = thread.unreadByAdmin > 0L
                        Card(
                            onClick = { onOpenThread(thread) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_chat_thread_${thread.studentUid}"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (hasUnread) IceBlueMist else PureWhite
                            ),
                            border = BorderStroke(
                                width = if (hasUnread) 1.5.dp else 1.dp,
                                color = if (hasUnread) RoyalBluePrimary else BlueBorderSoft
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(if (hasUnread) RoyalBluePrimary else SkyBlueLight),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = thread.studentName.take(1).uppercase().ifBlank { "S" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (hasUnread) PureWhite else RoyalBlueDeep,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = thread.studentName.ifBlank { "Student" },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = NavyDeep,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = formatChatTime(thread.lastMessageAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (hasUnread) RoyalBluePrimary else SlateTextSecondary
                                        )
                                    }
                                    Text(
                                        text = "UID: ${thread.studentUid.take(14)}… • ${thread.studentEmail}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoldDark,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = (if (thread.lastMessageSenderRole == "admin") "You: " else "") +
                                                thread.lastMessage.ifBlank { "No messages yet" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (hasUnread) NavyDeep else SlateTextSecondary,
                                            fontWeight = if (hasUnread) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (hasUnread) {
                                            Spacer(Modifier.width(8.dp))
                                            Surface(
                                                color = RoyalBluePrimary,
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = "${thread.unreadByAdmin}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = PureWhite,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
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
 * Admin Real-Time Conversation Thread Screen for replying to an individual student.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminChatThreadScreen(
    studentUid: String,
    thread: SupportChatThread?,
    studentProfile: UserProfile?,
    messagesState: UiState<List<ChatMessage>>,
    feedback: CommFeedbackState,
    onSendReply: (studentName: String, studentEmail: String, text: String) -> Unit,
    onMarkRead: () -> Unit,
    onDismissFeedback: () -> Unit,
    onBack: () -> Unit
) {
    var replyText by rememberSaveable(studentUid) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeVisible = imeBottomPx > 0

    val studentName = thread?.studentName?.ifBlank { null }
        ?: studentProfile?.fullName?.ifBlank { null }
        ?: "EDUSANGAM Student"
    val studentEmail = thread?.studentEmail?.ifBlank { null }
        ?: studentProfile?.email.orEmpty()

    LaunchedEffect(studentUid) {
        onMarkRead()
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            onMarkRead()
            listState.animateScrollToItem(messages.lastIndex)
        }
    }
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = BlueCanvasWhite,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(PureWhite)) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = studentName,
                                style = MaterialTheme.typography.titleMedium,
                                color = NavyDeep,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOf(studentEmail, "UID: ${studentUid.take(12)}…")
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = RoyalBluePrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("admin_chat_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = RoyalBlueDeep)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PureWhite)
                )
                HorizontalDivider(color = BlueBorderSoft)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {
            if (!feedback.message.isNullOrBlank() && feedback.isError) {
                Surface(color = ErrorContainerLight, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(feedback.message, style = MaterialTheme.typography.bodySmall, color = ErrorCrimson, modifier = Modifier.weight(1f))
                        IconButton(onClick = onDismissFeedback, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Compact Student Metadata Banner
            Surface(
                color = IceBlueMist,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Full UID: $studentUid",
                        style = MaterialTheme.typography.labelSmall,
                        color = NavyPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = studentProfile?.programmePref?.ifBlank { "STUDENT" } ?: "STUDENT",
                        containerColor = PureWhite,
                        contentColor = RoyalBlueDeep
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (messagesState) {
                    is UiState.Loading -> LoadingScreenBox("Loading conversation…")
                    is UiState.Error -> Box(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyAcademicState(
                            icon = Icons.Default.Chat,
                            title = "Error Loading Messages",
                            description = messagesState.message
                        )
                    }
                    is UiState.Success -> {
                        if (messages.isEmpty()) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyAcademicState(
                                    icon = Icons.Default.Chat,
                                    title = "No Messages Yet",
                                    description = "Send a reply below to start assisting $studentName."
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(messages, key = { idx, msg -> "amsg_${idx}_${msg.id}" }) { _, msg ->
                                    val isMine = msg.senderRole == "admin"
                                    ChatMessageBubble(
                                        message = msg,
                                        isMine = isMine
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ChatComposerBar(
                value = replyText,
                onValueChange = { replyText = it },
                isBusy = feedback.isBusy,
                placeholder = "Reply to $studentName…",
                inputTag = "admin_chat_reply_input",
                sendTag = "admin_chat_send_button",
                onSend = {
                    val text = replyText.trim()
                    if (text.isNotEmpty()) {
                        replyText = ""
                        onSendReply(studentName, studentEmail, text)
                    }
                }
            )
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    isMine: Boolean
) {
    val bubbleShape = if (isMine) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    }
    val bubbleColor = if (isMine) RoyalBluePrimary else PureWhite
    val textColor = if (isMine) PureWhite else NavyDeep
    val metaColor = if (isMine) PureWhite.copy(alpha = 0.78f) else SlateTextSecondary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            border = if (isMine) null else BorderStroke(1.dp, BlueBorderSoft),
            shadowElevation = 1.dp,
            modifier = Modifier.widthIn(min = 96.dp, max = 300.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!isMine && message.senderName.isNotBlank()) {
                    Text(
                        text = if (message.senderRole == "admin") "EDUSANGAM Admin" else message.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (message.senderRole == "admin") GoldDark else RoyalBluePrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor
                )
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatChatTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = metaColor
                    )
                    if (isMine) {
                        val isRead = message.status.equals("READ", ignoreCase = true)
                        Icon(
                            imageVector = if (isRead) Icons.Default.DoneAll else Icons.Default.Done,
                            contentDescription = if (isRead) "Read" else "Sent",
                            tint = if (isRead) GoldPrimary else metaColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatComposerBar(
    value: String,
    onValueChange: (String) -> Unit,
    isBusy: Boolean,
    placeholder: String,
    inputTag: String,
    sendTag: String,
    onSend: () -> Unit
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    Surface(
        color = PureWhite,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
    ) {
        Column {
            HorizontalDivider(color = BlueBorderSoft)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { if (it.length <= 1500) onValueChange(it) },
                    placeholder = { Text(placeholder) },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = RoyalBluePrimary,
                        unfocusedBorderColor = BlueBorderSoft,
                        focusedContainerColor = BlueCanvasWhite,
                        unfocusedContainerColor = BlueCanvasWhite
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusEvent { focusState ->
                            if (focusState.isFocused) {
                                scope.launch { bringIntoViewRequester.bringIntoView() }
                            }
                        }
                        .testTag(inputTag)
                )
                FilledIconButton(
                    onClick = onSend,
                    enabled = !isBusy && value.trim().isNotEmpty(),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = RoyalBluePrimary,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(sendTag)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                    }
                }
            }
        }
    }
}
