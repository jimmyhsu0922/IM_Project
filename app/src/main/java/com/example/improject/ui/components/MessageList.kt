package com.example.improject.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.improject.domain.ChatMessage
import kotlinx.coroutines.launch
import java.util.Calendar

/** 列表中的一列：日期分隔或一則訊息。 */
private sealed interface ChatRow {
    val key: String

    data class DateHeader(val label: String, override val key: String) : ChatRow
    data class Message(val message: ChatMessage) : ChatRow {
        override val key: String get() = message.id
    }
}

private fun dayKey(timestamp: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = timestamp }
    return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
}

private val WEEKDAYS = listOf("日", "一", "二", "三", "四", "五", "六")

/** 今天、昨天，或「11月16日（一）」。 */
private fun dayLabel(timestamp: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    val today = dayKey(now.timeInMillis)
    val yesterday = dayKey(now.apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis)
    return when (dayKey(timestamp)) {
        today -> "今天"
        yesterday -> "昨天"
        else -> "${target.get(Calendar.MONTH) + 1}月${target.get(Calendar.DAY_OF_MONTH)}日（${WEEKDAYS[target.get(Calendar.DAY_OF_WEEK) - 1]}）"
    }
}

private fun buildRows(messages: List<ChatMessage>): List<ChatRow> {
    val rows = mutableListOf<ChatRow>()
    var lastDay = -1
    messages.forEach { message ->
        val day = dayKey(message.timestamp)
        if (day != lastDay) {
            rows += ChatRow.DateHeader(dayLabel(message.timestamp), "day-$day")
            lastDay = day
        }
        rows += ChatRow.Message(message)
    }
    return rows
}

/**
 * 聊天訊息列表，學生端與老師端共用。
 * - 依日期加上分隔標題。
 * - 只有本來就在最底部（或是自己剛送出）時，新訊息才會自動捲到最底；
 *   正在往上看舊訊息時，改成顯示「有新訊息」按鈕，不會被拉走。
 * - 看到最底部時呼叫 onReadUpTo，用來計算未讀數。
 */
@Composable
fun MessageList(
    messages: List<ChatMessage>,
    myUid: String,
    modifier: Modifier = Modifier,
    viewerIsTeacher: Boolean = false,
    onPin: (ChatMessage) -> Unit = {},
    onEdit: (ChatMessage) -> Unit = {},
    onHide: (ChatMessage, Boolean) -> Unit = { _, _ -> },
    onReadUpTo: (Long) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val rows = remember(messages) { buildRows(messages) }

    // 使用者是否「跟著最底部」：只有使用者自己捲動時才會改變。
    var followBottom by remember { mutableStateOf(true) }
    var newCount by remember { mutableIntStateOf(0) }
    var seenLastId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollForward) ->
                if (scrolling) followBottom = !canScrollForward
            }
    }

    LaunchedEffect(rows) {
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        val previousLastId = seenLastId
        seenLastId = last.id
        if (previousLastId == null) {
            // 第一次載入：直接跳到最底，不播動畫。
            listState.scrollToItem(rows.lastIndex)
            return@LaunchedEffect
        }
        if (previousLastId == last.id) return@LaunchedEffect
        if (followBottom || last.senderId == myUid) {
            listState.animateScrollToItem(rows.lastIndex)
            followBottom = true
            newCount = 0
        } else {
            val previousIndex = messages.indexOfFirst { it.id == previousLastId }
            newCount += if (previousIndex >= 0) messages.size - 1 - previousIndex else 1
        }
    }

    LaunchedEffect(followBottom, messages.lastOrNull()?.id) {
        if (followBottom) {
            newCount = 0
            messages.lastOrNull()?.let { onReadUpTo(it.timestamp) }
        }
    }

    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is ChatRow.DateHeader -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(
                                row.label,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                    is ChatRow.Message -> MessageBubble(
                        message = row.message,
                        isMe = row.message.senderId == myUid,
                        viewerIsTeacher = viewerIsTeacher,
                        onPin = onPin,
                        onEdit = onEdit,
                        onHide = onHide
                    )
                }
            }
        }

        if (newCount > 0) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable {
                        scope.launch {
                            listState.animateScrollToItem(rows.lastIndex)
                            followBottom = true
                            newCount = 0
                        }
                    }
            ) {
                Text(
                    "↓ 有 $newCount 則新訊息",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}
