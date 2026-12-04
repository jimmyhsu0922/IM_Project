package com.example.improject.ui.student

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.improject.domain.AppUser
import com.example.improject.ui.chat.ChatViewModel
import com.example.improject.ui.components.AnnouncementBar
import com.example.improject.ui.components.AppHeader
import com.example.improject.ui.components.MessageList
import com.example.improject.ui.components.RoomSwitcher

/** 學生聊天室：可以在班級與各社團之間切換，只能用句子貼紙發言。 */
@Composable
fun StudentChatScreen(
    user: AppUser,
    onLogout: () -> Unit,
    onChangePassword: () -> Unit,
    chatViewModel: ChatViewModel = viewModel(key = "chat-${user.uid}")
) {
    LaunchedEffect(user) { chatViewModel.setMember(user) }
    LaunchedEffect(user.gradeBand) { chatViewModel.loadVocabulary(user.gradeBand) }

    val options by chatViewModel.roomOptions.collectAsState()
    val unread by chatViewModel.unread.collectAsState()
    var selectedRoom by rememberSaveable { mutableStateOf("") }
    // 管理員幫學生換班或退出社團時，原本選的聊天室可能已經不能進，改回第一個。
    val roomId = if (selectedRoom in user.roomIds) selectedRoom else user.roomIds.firstOrNull().orEmpty()

    LaunchedEffect(roomId) { chatViewModel.openRoom(roomId) }

    val room by chatViewModel.room.collectAsState()
    val loadedMessages by chatViewModel.messages.collectAsState()
    val messagesRoomId by chatViewModel.messagesRoomId.collectAsState()
    // 只顯示目前這間聊天室的訊息（切換的瞬間不會閃出上一間的內容）。
    val messages = if (messagesRoomId == roomId) loadedMessages else emptyList()
    val vocabulary by chatViewModel.vocabulary.collectAsState()
    val error by chatViewModel.error.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(error) {
        val text = error
        if (text != null) {
            chatViewModel.clearError()
            snackbar.showSnackbar(text)
        }
    }

    val lastMessage = messages.lastOrNull()
    val latestOtherMessage = if (lastMessage != null && lastMessage.senderId != user.uid) lastMessage else null
    val className = options.firstOrNull { it.id == user.primaryClassId }?.name.orEmpty()
    val seat = if (user.seatNo > 0) " ${user.seatNo} 號" else ""
    val subtitle = if (className.isBlank()) user.realName else "${user.realName}・$className$seat"

    Scaffold(
        topBar = {
            AppHeader(
                title = room?.name ?: "聊天室",
                subtitle = subtitle,
                onLogout = onLogout,
                onChangePassword = onChangePassword
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            RoomSwitcher(options, roomId, unread) { selectedRoom = it }

            if (roomId.isBlank()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("新學年還沒分班，請等老師安排好再回來看看。")
                }
                return@Column
            }

            AnnouncementBar(announcement = room?.announcement)

            key(roomId) {
                MessageList(
                    messages = messages,
                    myUid = user.uid,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    onReadUpTo = { chatViewModel.markRead(roomId, it) }
                )
            }

            VocabularyKeyboard(
                band = user.gradeBand,
                entries = vocabulary,
                latestOtherMessage = latestOtherMessage,
                onSend = { text, vocabId, category ->
                    chatViewModel.send(user, text, vocabId, category)
                }
            )
        }
    }
}
