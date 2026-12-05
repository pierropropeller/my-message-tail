# 小尾巴 (my-message-tail)

Android 懸浮窗 app：在 Claude / Grok 等 LLM app 的對話頁上放一條狀態列和一顆按鈕，點一下就把手機當下的狀態（位置、天氣、音樂、行程、電量、最後使用 App）組成文字，貼進輸入框並按發送。

規格書：小尾巴 Overlay App｜需求規格書 v0.1；高保真 mockup v42。

## 下載 APK

每次 push，GitHub Actions（`Build APKs`）都會產生：

| Artifact | 包名 | 簽名 |
| --- | --- | --- |
| `xiaoweiba-debug-<N>` | `app.xiaoweiba.debug` | repo 內固定的 `keystore/debug.keystore` |
| `xiaoweiba-release-<N>` | `app.xiaoweiba` | GitHub secrets 裡的 release key |

兩個包名不同，可以同時裝。`versionCode` = CI run number，新版可以直接蓋過舊版安裝，不用先解除安裝。

## Release 簽名

在 repo Settings → Secrets and variables → Actions 加 4 個 secret：

- `RELEASE_KEYSTORE_BASE64`：keystore 檔案的 base64
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

沒設定時 CI 只出 debug APK，release 步驟會略過並顯示 warning。keystore 一定要自己備份，換 key 的話 release 版就要解除安裝重裝。

## 架構

- `a11y/AutoSendService`：無障礙服務。事件驅動（debounce 300 ms）偵測前景目標 App 和對話頁，懸浮元素也畫在這裡（`TYPE_ACCESSIBILITY_OVERLAY`，所以不需要「顯示在其他 App 上層」權限），負責貼上 + 按發送。
- `overlay/`：狀態列、按鈕、toast、偵測測試面板。設定頁的預覽直接用同一個 View。
- `collect/`：網絡、位置（Nominatim）、天氣（Open-Meteo + 天文台）、行事曆、音樂（MediaSession）、電量、最後使用 App，以及 payload 模板。
- `health/`：Proxy（OkHttp 經 proxy 打 icanhazip）、Claude 官網狀態。
- `service/StatusService`：前台服務（specialUse + location），讓資料在背景持續更新。
- `ui/`：Jetpack Compose 設定頁。

Proxy 網址（含帳號密碼）用 Android Keystore 的 AES-GCM key 加密，`allowBackup=false`，不寫 log。
