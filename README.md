# 校園小神通

國小班級與社團的正向聊天 App。學生只能從句庫點選句子發言，老師可以自由輸入廣播、設定公告、隱藏不當訊息、查看互動統計，管理員在後台管理帳號、班級社團與句庫。

## 系統架構

```
Android App（Kotlin + Jetpack Compose）
├─ ui/       畫面與 ViewModel：auth 登入、student 學生、teacher 老師、admin 管理後台
├─ domain/   資料模型：AppUser、Room、ChatMessage、VocabEntry、Role、GradeBand
└─ data/     資料存取：Auth / User / School / Room / Vocabulary Repository
        │
        ▼
Firebase
├─ Authentication   帳號與密碼（學號轉成「學號@xiaoshentong.example.com」）
└─ Firestore        其餘資料，由 firestore.rules 控管權限
```

## 資料庫（Firestore）

| 集合 | 文件代碼 | 欄位 |
|---|---|---|
| `users` | Authentication 的 uid | account、realName、role（student / teacher / admin）、grade、classIds、clubIds（清單，可多個）、active、mustChangePassword、sessionId |
| `classes` | 例 `class-101` | name、grade、schoolYear |
| `clubs` | 例 `club-guitar` | name |
| `rooms` | 與班級或社團代碼相同 | name、type（class / club）、announcement（text、senderName、messageId） |
| `rooms/{id}/messages` | 自動產生 | text、senderId、senderName、senderRole、vocabId、category、timestamp、edited、hidden |
| `vocabulary` | 例 `lower_1` | text、category（1～7）、gradeBand（lower / middle / upper）、suggestions、teacherSuggestions、caution、enabled、order |

## 句庫

三個年段各 50 句，分成七類：問候與日常、回應與確認、讚美與肯定、感謝與道歉、關心與鼓勵、合作與團隊、求助與師生。
預設內容在 `data/seed/DefaultVocabulary.kt`，由管理員在後台「句庫」分頁按「匯入預設句庫」寫進資料庫。

- `suggestions`：同學收到這句時，推薦給同學的回應。
- `teacherSuggestions`：老師收到這句時，推薦給老師的回應。
- `caution`：這句容易被拿來反諷，後台會標示。

舊版資料的 `classId`、`clubId`（單一字串）仍可讀取，App 會自動當成只有一個班級或社團；管理員下次編輯該帳號時會改存成新格式。

## 權限（firestore.rules）

- 學生、老師只能讀寫自己所屬班級與社團的聊天室（一個人可以屬於多個）。
- 新訊息只能有固定的 8 個欄位，發送者代碼、姓名、角色都必須是本人。
- 學生送出的文字必須是「啟用中」句子本身或它的推薦回應，分類也要一致；停用的句子送不出去。
- 老師可以自由發言（最多 500 字）、編輯自己的訊息、隱藏或取消隱藏聊天室裡的訊息、設定或取消公告。
- 使用者只能修改自己資料中的兩個欄位：登入裝置代碼（sessionId），以及「下次登入要改密碼」（只能改成「否」）。
- 只有管理員能管理帳號、班級社團與句庫。
- 被停用的帳號讀不到任何資料；已登入的人被停用或移除時，App 會立刻登出。

## 資安設定

- Firestore 只用記憶體快取，聊天內容不會存在手機裡；關掉 App 就清空。
- 關閉 Android 備份與換機搬移（`allowBackup="false"`、`data_extraction_rules.xml`）。
- 同一個帳號只能在一台裝置上登入：在新裝置登入後，舊裝置會自動登出並顯示「此帳號已在其他裝置登入」。這是由 App 判斷，不是 Firebase 伺服器強制。
- 管理員建立的帳號第一次登入時，必須先改掉初始密碼。所有人都可以從右上角頭像選單「修改密碼」。
- 「建立示範資料」只出現在測試版（Debug）；正式版（Release）看不到。系統分頁另有「停用所有示範帳號」。

## 管理後台

- **帳號**：搜尋、依身分篩選、新增、編輯（可以改身分、班級、社團、啟用狀態）。
- **匯入名單**：選擇 CSV 檔批次建立帳號，欄位依序為 `身分,帳號,姓名,初始密碼,班級,社團`。
  班級、社團可填名稱或代碼，多個用 `;` 分開；學生只能有一個班級；第一列是標題會自動略過；檔案可以是 UTF-8 或 Big5。

  ```
  身分,帳號,姓名,初始密碼,班級,社團
  學生,10105,王大同,abc12345,一年一班,吉他社
  老師,T102,李美華,abc12345,一年一班;一年二班,
  ```
- **班級社團**：新增、刪除（還有成員的不能刪），顯示成員人數。
- **句庫**：新增、編輯、刪除、啟用或停用；「匯入預設句庫」可選「只補上缺少的」或「全部還原」。
- **系統**：學年升級（一到五年級升到下一年級的同號班級，六年級停用；每學年只能按一次）、停用示範帳號。

## 聊天室功能

- 一個人有多個班級或社團時，上方會出現切換列，括號內是未讀數。
- 訊息顯示時間，並以「今天／昨天／日期」分隔。
- 往上看舊訊息時不會被新訊息拉回底部，改出現「有新訊息」按鈕。
- 學生：分類有圖示可直接點選；每次送出後 1.5 秒內不能再送，避免洗版。
- 老師：右上角是統計（可選本週、本月、全部）；長按訊息可編輯、設為公告或隱藏。

## 第一次設定（Firebase 主控台，專案 im-project-f798b）

1. **Authentication → 登入方式**：啟用「電子郵件／密碼」。
2. **Authentication → 使用者 → 新增使用者**：電子郵件填 `admin@xiaoshentong.example.com`，密碼自訂（至少 6 碼）。
3. **Firestore Database → 規則**：貼上本專案根目錄 `firestore.rules` 的全部內容，按「發布」。
4. 在 App 用帳號 `admin` 和剛才的密碼登入，進入管理後台。
5. 用 Debug 版安裝時，到「系統」分頁按「建立示範資料」。

舊版的 `users`、`messages`、`announcements` 資料不再使用。舊 `users` 文件含明碼密碼，建議在主控台刪除。

## 示範帳號（密碼皆為 demo1234）

| 身分 | 帳號 | 班級 |
|---|---|---|
| 老師 | T101、T301、T501 | 一年一班、三年一班、五年一班 |
| 學生 | 10101～10104 | 一年一班（低年級句庫） |
| 學生 | 30101～30104 | 三年一班（中年級句庫） |
| 學生 | 50101～50104 | 五年一班（高年級句庫） |

T101 另帶吉他社、T301 另帶熱音社；學生座號單數在吉他社、雙數在熱音社。

## 已知限制

- 管理員無法在 App 內重設別人的密碼或刪除帳號，需到 Firebase 主控台操作；App 內可以「停用」帳號。
- 互動統計最多計算所選期間內最近 2000 則訊息。
- 訊息時間使用手機時間，手機時間不準時排序可能不正確。
- 「隱藏訊息」只是讓學生畫面看不到內容，訊息仍在資料庫中。
- 沒有推播通知（需要 Cloud Functions 付費方案），以聊天室未讀數代替。
- CSV 匯入受 Firebase 限制，同一個網路每小時約只能建立 100 個帳號。
- 套件代碼仍是 `com.example.improject`，僅供校內安裝，不能上架 Google Play。
