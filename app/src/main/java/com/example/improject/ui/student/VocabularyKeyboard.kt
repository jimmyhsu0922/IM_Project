package com.example.improject.ui.student

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.improject.domain.CATEGORY_COUNT
import com.example.improject.domain.ChatMessage
import com.example.improject.domain.GradeBand
import com.example.improject.domain.VocabEntry
import com.example.improject.ui.theme.CrayonEdges
import kotlinx.coroutines.delay

/** 七個分類的小圖示，讓還不太識字的學生也能分辨。順序對應分類 1～7。 */
private val CATEGORY_ICONS = listOf("👋", "👌", "👍", "🙏", "💗", "🤝", "🙋")

/** 每次送出後要等多久才能再送（避免連點洗版）。 */
private const val COOLDOWN_MS = 1500L

/** 一張貼紙的高度與間距；貼紙區最多顯示 4 排（8 張），剛好放得下一整類。 */
private val STICKER_HEIGHT = 56.dp
private val STICKER_GAP = 8.dp
private val GRID_MAX_HEIGHT = STICKER_HEIGHT * 4 + STICKER_GAP * 3

/**
 * 學生的「句子貼紙」：只能點選句庫裡的句子發言。
 * 別人傳來的最新一句若在句庫裡，最上面會出現奶油黃的「可以這樣回」。
 *
 * onSend(文字, 句子代碼, 分類)：送出推薦回應時，句子代碼是「被回應的那一句」的代碼，
 * 安全規則會檢查文字確實是該句子本身或它的推薦回應。
 */
@Composable
fun VocabularyKeyboard(
    band: GradeBand,
    entries: List<VocabEntry>,
    latestOtherMessage: ChatMessage?,
    onSend: (text: String, vocabId: String, category: Int) -> Unit
) {
    val trayShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    if (entries.isEmpty()) {
        Surface(
            shape = trayShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "句庫還是空的。請老師或管理員先匯入句子。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp)
            )
        }
        return
    }

    var selectedCategory by rememberSaveable { mutableStateOf(1) }
    // 已經回應過的訊息代碼：回應後就收起推薦，避免干擾。
    var answeredMessageId by remember { mutableStateOf("") }
    // 送出後短暫冷卻：貼紙變淡、點了沒反應。
    var coolingDown by remember { mutableStateOf(false) }
    LaunchedEffect(coolingDown) {
        if (coolingDown) {
            delay(COOLDOWN_MS)
            coolingDown = false
        }
    }

    val matched: VocabEntry? = remember(latestOtherMessage, entries) {
        val target = latestOtherMessage?.text?.trim().orEmpty()
        if (target.isBlank() || latestOtherMessage?.hidden == true) null
        else entries.firstOrNull { it.text.trim() == target }
    }
    val latestId = latestOtherMessage?.id.orEmpty()
    val suggestions: List<String> =
        if (matched != null && latestId.isNotBlank() && latestId != answeredMessageId) {
            matched.suggestions
        } else {
            emptyList()
        }
    val matchedId = matched?.id.orEmpty()
    val matchedCategory = matched?.category ?: 0

    fun send(text: String, vocabId: String, category: Int) {
        if (coolingDown) return
        onSend(text, vocabId, category)
        answeredMessageId = latestId
        coolingDown = true
    }

    val colorIndex = (selectedCategory - 1).coerceIn(0, CATEGORY_COUNT - 1)

    Surface(
        shape = trayShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(top = 14.dp, bottom = 12.dp)) {

            // 推薦回應：放在最上面，因為它是「現在最適合說的話」
            AnimatedVisibility(
                visible = suggestions.isNotEmpty(),
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(16.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "可以這樣回",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(suggestions) { suggestion: String ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .alpha(if (coolingDown) 0.5f else 1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !coolingDown) { send(suggestion, matchedId, matchedCategory) }
                            ) {
                                Text(
                                    text = suggestion,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("句子貼紙", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (coolingDown) "送出了！" else "點一句就送出",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 分類：直接點選，不用再打開選單
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                items((1..CATEGORY_COUNT).toList()) { category: Int ->
                    val isSelected = selectedCategory == category
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .selectable(isSelected, role = Role.Tab) { selectedCategory = category }
                    ) {
                        Text(
                            text = CATEGORY_ICONS[category - 1] + " " + band.categoryName(category),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 11.dp)
                        )
                    }
                }
            }

            val filtered = remember(selectedCategory, entries) {
                entries.filter { it.category == selectedCategory }
            }

            // 貼紙：一次顯示整個分類（最多 4 排），不用在小框框裡滑
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(STICKER_GAP),
                verticalArrangement = Arrangement.spacedBy(STICKER_GAP),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = GRID_MAX_HEIGHT)
                    .padding(horizontal = 14.dp)
            ) {
                items(filtered, key = { it.id }) { vocab: VocabEntry ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, CrayonEdges[colorIndex]),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(STICKER_HEIGHT)
                            .alpha(if (coolingDown) 0.5f else 1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !coolingDown) { send(vocab.text, vocab.id, vocab.category) }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = vocab.text,
                                fontSize = 17.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
