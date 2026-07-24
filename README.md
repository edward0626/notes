# 今日記事 2（Google 帳號版）

跟第一版（`../notes`）功能一樣，但同步方式改成：**每個使用者用自己的 Google 帳號登入，資料寫進他自己 Drive 裡的隱藏「應用程式資料」空間（`drive.appdata`）**。

- 不需要你自己架後端、不需要 Apps Script、不需要共用 TOKEN
- 使用者的資料**只存在他自己的 Google 帳號裡**，你完全看不到、也不用保管
- 因為是 `appdata`，這個檔案**不會出現在使用者的 Drive 網頁介面**中，使用者自己也看不到/找不到（跟你提到的那個股市記帳程式一樣）

操作邏輯與第一版相同：點「今天」新增、點項目切換完成（隔天自動清除已完成項目）、長按項目刪除。

## 一、你需要先做的事：申請 Google OAuth Client ID

這一步只有你（開發者）需要做一次，使用你自己的 Google 帳號：

1. 前往 [console.cloud.google.com](https://console.cloud.google.com) → 建立新專案
2. 「API 和服務」→「已啟用的 API」→ 搜尋並啟用 **Google Drive API**
3. 「API 和服務」→「OAuth 同意畫面」
   - 使用者類型選「外部」
   - 填 App 名稱、你的聯絡 email
   - **狀態保持「測試中」即可**，不用送審。「測試使用者」欄位加入你自己與你想讓誰先用的 Google 帳號（最多 100 個），這些帳號登入時不需要通過 Google 審查、也不會看到警告畫面之外的阻擋
   - 如果之後想開放給不特定大眾（不用手動加白名單），要把狀態改成「已發布」；`drive.appdata` 屬於敏感（sensitive）範圍，Google 官方是否要求人工審查會依你當時申請的實際情況而定，建議屆時直接照 Google 主控台當下顯示的指示走
4. 「憑證」→「建立憑證」→「OAuth 用戶端 ID」→ 應用程式類型選「網頁應用程式」
5. 「已授權的 JavaScript 來源」加入你會用來開啟這個網頁的網址，例如：
   - 本機測試：`http://localhost:4174`
   - 正式部署後的網域，例如：`https://你的帳號.github.io`
6. 建立後複製那組 **Client ID**（`xxxxxxxx.apps.googleusercontent.com`，不是密碼，可以放心寫進前端程式碼）

## 二、把 Client ID 填入程式

打開 `index.html`，找到這一行並替換成你剛剛複製的值：

```js
const CLIENT_ID = '請貼上你的 Client ID（xxxx.apps.googleusercontent.com）';
```

## 三、使用方式

1. 開啟網頁 → 點右上角 ⚙ → 「使用 Google 登入」
2. 第一次登入會跳出 Google 的同意畫面，只會要求「查看、編輯、建立此應用程式使用的 Google Drive 專屬設定資料」這一項權限（對應 `drive.appdata`），不會要求存取你其他任何檔案
3. 之後每次修改會在 1.5 秒後自動同步；開啟或回到前景時會自動嘗試讀取最新資料
4. 換一台裝置，用同一個 Google 帳號登入，就能看到同一份資料
5. ⚙ 面板裡的「登出」會撤銷這次登入的授權（下次要重新登入）

## 部署到網路（讓手機也能開）

跟第一版一樣，把整個資料夾傳到 GitHub Pages / Cloudflare Pages 等靜態網站服務，記得把該網址加進「已授權的 JavaScript 來源」（步驟一之 5）。手機 Chrome 開啟後可「加入主畫面」變成類似 App 的獨立圖示。

## 與第一版（TOKEN/Apps Script）的差異

| | 第一版（`../notes`） | 第二版（本目錄） |
|---|---|---|
| 同步方式 | 你自己的 Apps Script + 共用 TOKEN | 每個使用者自己的 Google 帳號 OAuth |
| 資料存放位置 | 你 Drive 根目錄的一般檔案 | 使用者自己 Drive 的隱藏 appDataFolder |
| 使用者能否自己看到檔案 | 可以（一般檔案） | 不行（隱藏空間，僅此 App 存取） |
| 適合場景 | 只有你自己用 | 想讓多個使用者各自使用、你不想保管任何人的資料 |

## 已知限制

- Google 核發的存取權杖（access token）約 1 小時後過期；回到前景時會自動嘗試「靜默」重新取得，若瀏覽器封鎖第三方 Cookie/彈出視窗（例如 iOS Safari 私密瀏覽），可能需要手動再次按「使用 Google 登入」
- 本機用 `file://` 直接雙擊開啟 `index.html` 時，Google 登入通常無法運作，請透過 `http://` 或 `https://` 網址開啟（可用 `python -m http.server` 之類的工具本機測試）
