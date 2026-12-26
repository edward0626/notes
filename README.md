# 今日記事

每日待辦記事，電腦用網頁、手機用 Android App 與桌面小工具，兩邊同步同一份資料。

- **網頁版**（本目錄的 `index.html`）：電腦瀏覽器直接開，也可以在手機「加入主畫面」
- **Android App**（`android/`）：提供桌面小工具，不用開 App 就能瀏覽、新增、完成、刪除
- **同步**：每個使用者用自己的 Google 帳號登入，資料寫進他自己雲端硬碟的隱藏「應用程式資料」空間（`drive.appdata`）。不需要後端，開發者看不到任何人的資料，這個檔案也不會出現在使用者的雲端硬碟檔案清單裡

![桌面小工具](android/widget-preview.png)

## 操作方式

| | 網頁版 | Android App | 桌面小工具 |
|---|---|---|---|
| 新增 | 點「今天」→ 輸入 → Enter | 點「今天」或下方輸入框 | 點「今天」或「＋」 |
| 完成／取消完成 | 點項目 | 點項目 | 點項目 |
| 刪除 | 已完成項目右邊的 ✕，或長按 | 已完成項目右邊的 ✕，或長按 | 已完成項目右邊的 ✕ |
| 看完成紀錄 | 右上角「紀錄」 | — | — |
| 手動同步 | 自動（修改後 1.5 秒、每分鐘、回到分頁時） | 右上角 ⟳ | ⟳ |

已完成的項目隔天會自動從清單清除，並寫進「完成紀錄」永久保存。

## 完成紀錄與統計

網頁版右上角點「紀錄」：

- 用 ‹ › 切換月份，看該月完成幾筆、以及依日期分組的完成清單（含完成時間）
- 「匯出本月 CSV」「匯出全部 CSV」：下載後用 Excel 或 Google 試算表開啟，自行做進一步分析。欄位為完成日期、完成時間、星期、內容

規則：

- 只有**完成過**的項目會進紀錄（隔天自動清除，或按 ✕ 清掉都算）；沒完成就直接刪掉的不算
- 紀錄從這個功能上線後才開始累積
- 要登入 Google 才會永久保存；沒登入時只看得到這台裝置最近 30 天內的完成項目
- Android App 目前只負責把完成的項目寫進紀錄，檢視與匯出請用網頁版

## 一、Google Cloud 設定（開發者做一次）

網頁版和 Android App **必須建在同一個 Google Cloud 專案裡**，兩邊才會讀寫到同一個檔案。

1. 前往 [console.cloud.google.com](https://console.cloud.google.com) → 建立新專案
2. 「API 和服務」→「已啟用的 API」→ 搜尋並啟用 **Google Drive API**
3. 「API 和服務」→「OAuth 同意畫面」
   - 使用者類型選「外部」，填 App 名稱與聯絡 email
   - 狀態保持「測試中」即可開發，在「測試使用者」加入你自己的 Google 帳號（最多 100 個）
4. 「憑證」→「建立憑證」→「OAuth 用戶端 ID」，**建立兩組**：

### 網頁用（應用程式類型：網頁應用程式）

- 「已授權的 JavaScript 來源」加入會用來開啟網頁的網址，例如 `http://localhost:4174` 與 `https://你的帳號.github.io`
- 建立後複製 Client ID（`xxxx.apps.googleusercontent.com`，不是密碼，可以寫進前端程式碼），貼到 `index.html` 的這一行：

```js
const CLIENT_ID = '請貼上你的 Client ID（xxxx.apps.googleusercontent.com）';
```

### Android 用（應用程式類型：Android）

- 套件名稱：`io.github.edward0626.todaynotes`
- SHA-1 憑證指紋：簽署 APK 的金鑰指紋。開發期間用本機的除錯金鑰，用這個指令取得：

```powershell
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -storepass android -alias androiddebugkey
```

- Android 這組**不需要**把 Client ID 貼進程式，Google 會用「套件名稱 + 簽章指紋」認出這個 App
- 換一台電腦建置、或之後上架 Google Play（Play 會用它自己的金鑰重新簽署），指紋都會不同，要各自再加一組 Android 用戶端 ID

## 二、網頁版

純靜態網頁，沒有建置步驟。本機測試：

```powershell
python -m http.server 4174
```

然後開 `http://localhost:4174`，點右上角 ⚙ →「使用 Google 登入」。直接雙擊 `index.html`（`file://`）時 Google 登入無法運作。

部署：把根目錄的 `index.html`、`sw.js`、`manifest.json`、`icon.svg` 放到 GitHub Pages 等靜態網站服務，並把網址加進「已授權的 JavaScript 來源」。

> 改版後記得把 `sw.js` 裡的 `CACHE` 名稱換掉（例如 `daily-notes-v5`），否則已開過的裝置會繼續看到舊版。

## 三、Android App 與桌面小工具

需要 Android Studio（內含 JDK 與 Android SDK）。可以用 Android Studio 開啟 `android/` 資料夾直接執行，或用指令建置：

```powershell
cd android; $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat assembleDebug
```

產生的 APK 在 `android/app/build/outputs/apk/debug/app-debug.apk`。手機開啟「USB 偵錯」接上電腦後安裝：

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r android\app\build\outputs\apk\debug\app-debug.apk
```

安裝後：

1. 開啟「今日記事」App → 點左下角「使用 Google 登入」，選帳號並同意
2. 回到桌面，長按空白處 →「小工具」→ 找到「今日記事」拖到桌面，可拉大小
3. 小米／HyperOS 等系統建議到 App 的設定裡開啟「自動啟動」並把省電策略設為「無限制」，背景同步才不會被系統擋掉

小工具的同步時機：在手機上有任何修改後立刻同步；另外每 15 分鐘（Android 允許的最短間隔）自動抓一次電腦上的變更，想馬上看到就點「⟳」。

### 程式結構

| 檔案 | 用途 |
|---|---|
| `Store.kt` | 本機資料檔、跨日清除、與雲端內容逐筆合併 |
| `DriveSync.kt` | 取得 Google 授權、讀寫雲端硬碟 appDataFolder |
| `Sync.kt` | 背景同步排程（WorkManager） |
| `MainActivity.kt` | App 主畫面與 Google 登入 |
| `AddActivity.kt` | 從小工具跳出的快速新增對話框 |
| `NotesWidget.kt` | 桌面小工具 |

## 同步的運作方式

雲端只有一個檔案 `daily-notes-data.json`，網頁與 App 共用同一種格式：

```json
{ "date": "2026-12-26", "updatedAt": 0,
  "items": [ { "id": "…", "text": "…", "done": false, "createdAt": 0, "updatedAt": 0, "deleted": false } ] }
```

每一筆都有自己的 `updatedAt`，同步時逐筆比對、取較新的那一筆，所以電腦和手機各自修改不同項目不會互相蓋掉。刪除會留下 `deleted: true` 的記號讓另一台裝置知道要刪，30 天後才真正移除。

完成紀錄另外按月存成 `history-YYYY-MM.json`（同樣在隱藏空間），每天的同步不會因為紀錄變多而變慢：

```json
{ "month": "2026-12", "items": [ { "id": "…", "text": "…", "doneAt": 0 } ] }
```

項目標成完成時會記下 `doneAt`；之後從清單消失時，網頁或 App 任一邊同步都會把它補進當月的檔案（依 `id` 去重複，兩邊都寫也不會重複）。

## 上架 Google Play 前要做的事

- OAuth 同意畫面改成「已發布」（「測試中」只有手動加入的測試使用者能登入）
- 在 Play Console 取得「應用程式簽署金鑰」的 SHA-1，再建立一組 Android 用戶端 ID
- 準備隱私權政策頁面（可放在 GitHub Pages）
- 建立上傳用的簽署金鑰並設定 release 建置（目前只有除錯版）

## 已知限制

- 網頁版的 Google 存取權杖約 1 小時過期，過期時會自動嘗試靜默重新取得；若瀏覽器封鎖彈出視窗或第三方 Cookie，需要手動再按一次「使用 Google 登入」
- 桌面小工具無法「長按」個別項目（Android 小工具的限制），所以刪除改成：先點一下標成完成，再點右邊的 ✕
- App 的「停止同步」只是讓這台手機不再同步，不會撤銷 Google 帳號的授權；要撤銷請到 Google 帳號的「第三方應用程式與服務」移除
