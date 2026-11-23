package com.example.improject.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.improject.data.AuthRepository
import com.example.improject.data.LocalPrefs
import com.example.improject.data.RoomRepository
import com.example.improject.data.SchoolRepository
import com.example.improject.data.VocabularyRepository
import com.example.improject.data.toFriendlyMessage
import com.example.improject.domain.AppUser
import com.example.improject.domain.ChatMessage
import com.example.improject.domain.GradeBand
import com.example.improject.domain.Room
import com.example.improject.domain.RoomOption
import com.example.improject.domain.VocabEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import java.util.Calendar

/** 互動統計的時間範圍。 */
enum class StatsRange(val label: String) {
    WEEK("本週"),
    MONTH("本月"),
    ALL("全部")
}

/** 聊天室畫面的狀態，學生端與老師端共用。 */
class ChatViewModel : ViewModel() {
    private val auth = AuthRepository()
    private val rooms = RoomRepository()
    private val school = SchoolRepository()
    private val vocabularyRepo = VocabularyRepository()

    private val _room = MutableStateFlow<Room?>(null)
    val room: StateFlow<Room?> = _room

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    /** messages 目前是哪個聊天室的訊息；切換聊天室的瞬間可以用來避免顯示到上一間的訊息。 */
    private val _messagesRoomId = MutableStateFlow("")
    val messagesRoomId: StateFlow<String> = _messagesRoomId

    /** 目前年段（老師是全部年段）「已啟用」的句子。 */
    private val _vocabulary = MutableStateFlow<List<VocabEntry>>(emptyList())
    val vocabulary: StateFlow<List<VocabEntry>> = _vocabulary

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    // ---------- 聊天室名稱 ----------
    private val classNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val clubNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val memberRooms = MutableStateFlow<Pair<List<String>, List<String>>>(emptyList<String>() to emptyList())

    /** 這個人可以進入的聊天室，含名稱。 */
    val roomOptions: StateFlow<List<RoomOption>> =
        combine(memberRooms, classNames, clubNames) { (classIds, clubIds), classMap, clubMap ->
            classIds.map { RoomOption(it, classMap[it] ?: "班級", isClub = false) } +
                clubIds.map { RoomOption(it, clubMap[it] ?: "社團", isClub = true) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---------- 未讀數 ----------
    private var myUid: String = ""
    private val recentByRoom = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val lastReadByRoom = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val currentRoom = MutableStateFlow("")

    /** 其他聊天室有幾則別人傳來、還沒看過的訊息（最多算到最近 50 則）。 */
    val unread: StateFlow<Map<String, Int>> =
        combine(recentByRoom, lastReadByRoom, currentRoom) { recent, lastRead, current ->
            recent.mapValues { (roomId, list) ->
                if (roomId == current) {
                    0
                } else {
                    val read = lastRead[roomId] ?: 0L
                    list.count { it.senderId != myUid && it.timestamp > read }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // ---------- 統計 ----------
    private val _stats = MutableStateFlow<List<ChatMessage>?>(null)
    /** null 表示讀取中。 */
    val stats: StateFlow<List<ChatMessage>?> = _stats

    private var currentRoomId: String = ""
    private var roomJob: Job? = null
    private var vocabularyJob: Job? = null
    private var namesJob: Job? = null
    private var unreadJob: Job? = null
    private var watchedRooms: List<String> = emptyList()

    /**
     * 依使用者的班級與社團準備聊天室清單、名稱與未讀數。
     * 使用者資料改變（例如管理員幫他換班）時再呼叫一次即可。
     */
    fun setMember(user: AppUser) {
        myUid = user.uid
        memberRooms.value = user.classIds to user.clubIds
        if (namesJob == null) {
            namesJob = viewModelScope.launch {
                launch {
                    try {
                        school.observeClasses().collect { list -> classNames.value = list.associate { it.id to it.name } }
                    } catch (e: Exception) {
                        report(e)
                    }
                }
                launch {
                    try {
                        school.observeClubs().collect { list -> clubNames.value = list.associate { it.id to it.name } }
                    } catch (e: Exception) {
                        report(e)
                    }
                }
            }
        }
        val roomIds = user.roomIds
        if (roomIds != watchedRooms) {
            watchedRooms = roomIds
            lastReadByRoom.value = roomIds.associateWith { LocalPrefs.lastRead(user.uid, it) }
            recentByRoom.value = emptyMap()
            unreadJob?.cancel()
            unreadJob = viewModelScope.launch {
                roomIds.forEach { roomId ->
                    launch {
                        try {
                            rooms.observeRecent(roomId, UNREAD_WINDOW).collect { list ->
                                recentByRoom.value = recentByRoom.value + (roomId to list)
                            }
                        } catch (e: Exception) {
                            report(e)
                        }
                    }
                }
            }
        }
    }

    /** 切換聊天室：先停掉舊的監聽，避免舊聊天室的資料蓋到新畫面。 */
    fun openRoom(roomId: String) {
        if (roomId == currentRoomId) return
        currentRoomId = roomId
        currentRoom.value = roomId
        roomJob?.cancel()
        _room.value = null
        _messages.value = emptyList()
        _messagesRoomId.value = ""
        if (roomId.isBlank()) return
        roomJob = viewModelScope.launch {
            launch {
                try {
                    rooms.observeRoom(roomId).collect { _room.value = it }
                } catch (e: Exception) {
                    report(e)
                }
            }
            launch {
                try {
                    rooms.observeMessages(roomId).collect {
                        _messages.value = it
                        _messagesRoomId.value = roomId
                    }
                } catch (e: Exception) {
                    report(e)
                }
            }
        }
    }

    /** 畫面捲到最底、看到最新訊息時呼叫，記下這個聊天室讀到哪裡。 */
    fun markRead(roomId: String, timestamp: Long) {
        if (roomId.isBlank() || roomId != currentRoomId || myUid.isBlank()) return
        LocalPrefs.setLastRead(myUid, roomId, timestamp)
        lastReadByRoom.value = lastReadByRoom.value + (roomId to LocalPrefs.lastRead(myUid, roomId))
    }

    fun loadVocabulary(band: GradeBand) {
        vocabularyJob?.cancel()
        vocabularyJob = viewModelScope.launch {
            try {
                vocabularyRepo.observeBand(band).collect { list ->
                    _vocabulary.value = list.filter { it.enabled }
                }
            } catch (e: Exception) {
                report(e)
            }
        }
    }

    /** 老師端：載入全部年段已啟用的句子。 */
    fun loadAllVocabulary() {
        vocabularyJob?.cancel()
        vocabularyJob = viewModelScope.launch {
            try {
                vocabularyRepo.observeAll().collect { list ->
                    _vocabulary.value = list.filter { it.enabled }
                }
            } catch (e: Exception) {
                report(e)
            }
        }
    }

    fun send(sender: AppUser, text: String, vocabId: String = "", category: Int = 0) {
        val clean = text.trim()
        if (clean.isBlank() || currentRoomId.isBlank()) return
        rooms.sendMessage(currentRoomId, sender, clean, vocabId, category) { report(it) }
    }

    fun editMessage(message: ChatMessage, newText: String) {
        val clean = newText.trim()
        if (clean.isBlank() || currentRoomId.isBlank()) return
        rooms.editMessage(currentRoomId, message.id, clean) { report(it) }
    }

    fun setHidden(message: ChatMessage, hidden: Boolean) {
        if (currentRoomId.isBlank()) return
        rooms.setHidden(currentRoomId, message.id, hidden) { report(it) }
    }

    fun setAnnouncement(message: ChatMessage) {
        if (currentRoomId.isBlank()) return
        rooms.setAnnouncement(currentRoomId, message) { report(it) }
    }

    fun clearAnnouncement() {
        if (currentRoomId.isBlank()) return
        rooms.clearAnnouncement(currentRoomId) { report(it) }
    }

    /** 讀取目前聊天室在某個時間範圍內的訊息，給互動統計使用。 */
    fun loadStats(range: StatsRange) {
        val roomId = currentRoomId
        if (roomId.isBlank()) return
        _stats.value = null
        viewModelScope.launch {
            try {
                _stats.value = rooms.loadMessagesSince(roomId, rangeStart(range), STATS_LIMIT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _stats.value = emptyList()
                report(e)
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    private fun report(e: Throwable) {
        if (e is CancellationException) return
        // 已經登出：監聽被伺服器中斷是正常的，不需要提示。
        if (auth.currentUid == null) return
        _error.value = e.toFriendlyMessage()
    }

    private fun rangeStart(range: StatsRange): Long? {
        if (range == StatsRange.ALL) return null
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        if (range == StatsRange.WEEK) {
            // 一週從星期一開始。
            val daysFromMonday = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7
            calendar.add(Calendar.DAY_OF_MONTH, -daysFromMonday)
        } else {
            calendar.set(Calendar.DAY_OF_MONTH, 1)
        }
        return calendar.timeInMillis
    }

    private companion object {
        const val UNREAD_WINDOW = 50L
        const val STATS_LIMIT = 2000L
    }
}
