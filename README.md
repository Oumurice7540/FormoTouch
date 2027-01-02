# 指界 FormoTouch v2.0｜動態多頁 Kiosk＋FormoTag 雙模無障礙觸控導引系統

![Android](https://img.shields.io/badge/Android-API%2029%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.12.01-4285F4?logo=jetpackcompose&logoColor=white)
![CameraX](https://img.shields.io/badge/CameraX-1.4.1-0F9D58)
![MediaPipe](https://img.shields.io/badge/MediaPipe-0.10.14-0097A7)
![OpenCV](https://img.shields.io/badge/OpenCV-4.10.0-5C3EE8?logo=opencv&logoColor=white)
![ML Kit](https://img.shields.io/badge/ML%20Kit-Chinese%20OCR%20v2-F4B400)
![Offline](https://img.shields.io/badge/Offline-100%25%20On--Device-006955)
![Version](https://img.shields.io/badge/Version-2.0.0%20(versionCode%207)-1E88E5)

## v2.0 育秀盃定案升級重點（動態多頁 Kiosk＋FormoTag 雙模）

1. **主戰場升級（打贏 10 元凸點貼紙）**：聚焦凸點貼紙完全失效的**動態多頁全平面觸控 Kiosk**（醫院非交易報到取號機、連鎖餐飲點餐機），內建 3 步驟多頁先驗與 [output/KioskPractice.html](output/KioskPractice.html)（含真實 OpenCV `DICT_4X4_50` 四角微定位角標與一鍵突發彈窗）。
2. **FormoTag 雙模架構（有標記拉滿精度、無標記保底運作）**：
   - **NFC 秒啟入口**（`formotouch://kiosk/<id>`）：靠卡離線載入機台語意先驗 JSON（仍強制維持零 `INTERNET` 權限）。
   - **四角微定位角標 6DoF 內插（`FiducialTracker.kt`）**：以四點內插消滅單點外推誤差（`< 2 mm`），手部遮擋 1–2 角仍可維持鎖定；無貼紙機台自動無縫降級回 `PanelTracker` 無標記追蹤。
3. **50ms 語意先驗＋即時 Drift Check（`DriftChecker.kt`）**：進頁時快速核對預期文字，遇菜單改版或突發促銷彈窗（如「加購 39 元薯條」）立即偵測 Drift 並降級即時本地 OCR 重定位。
4. **人因與社交體感升級**：指尖安全懸空上限擴充至 **30–50 mm**（高空完成 XY 對準，聽到「到了，請垂直輕點」再落下）；新增 **藍牙／骨傳導耳機優先音訊分流**（未接耳機時可自動切低干擾／純震動）與本機先驗 JSON 匯入／匯出記憶庫。

### 國際競品防禦與商業模式定位

| 比較項目 | 10 元凸點貼紙 | Apple Point and Speak | 西班牙 NaviLens | **指界 FormoTouch v2.0** |
| :--- | :--- | :--- | :--- | :--- |
| 適用場域 | 固定單頁家電 | 需高價 LiDAR iPhone Pro | 10m → 1m 找尋機台位置 | **30cm → 0cm 動態多頁觸控操作閉環**（與 NaviLens 上下游互補） |
| 導引方式 | 實體摸索 | 被動「指到哪唸到哪」（易誤觸電容屏） | 遠距靜態標牌播報 | **主動四區段導引＋高風險鍵紅區攔截＋四態狀態核對** |
| 動態彈窗／斜拍 | 無法應對翻頁 | 依賴 LiDAR 感測 | 不適用動態螢幕 | **四角微標記內插＋50ms Drift Check＋無標記保底** |
| 商業落地 | 一次性小物 | 綁定高價蘋果生態 | 市政／場館採購 | **B2B2G Kiosk 系統整合商標案無障礙授權（SI）＋企業 ESG 專案包** |

> **FormoTouch — Offline Adaptive Touch Guidance for Flat Appliance Panels**
>
> Hearing a list of button labels does not tell a blind or low-vision user where to tap. **FormoTouch (指界)** is a 100% offline Android accessibility prototype built for flat, tactile-free Chinese touch panels (such as washing machines). Using on-device ML Kit Chinese OCR, MediaPipe 21-point hand tracking, OpenCV multi-view panel localization, and IMU-based parallax compensation, it guides the user's index finger with speech, radar tones, and haptic vibration, pauses immediately whenever tracking or tilt becomes unreliable, and verifies panel status text after tapping—without modifying the appliance or sending any data over the network.

> [!WARNING]
> 本專案為 **Android 10（API 29）以上 ARM64 手機測試原型**，目前**尚未完成真實視障者或一般家電實測驗證**。請先使用無實際作用的離線模擬練習面板或斷電面板測試，**請勿用於付款、加熱、醫療、門禁或其他可能產生實際後果的操作**。

---

## 目錄

1. [專案簡介與開發動機](#1-專案簡介與開發動機)
2. [視障者使用情境](#2-視障者使用情境)
3. [系統核心功能（v1.5.0）](#3-系統核心功能v150)
4. [技術架構](#4-技術架構)
5. [系統運作流程圖](#5-系統運作流程圖)
6. [Android App 功能截圖](#6-android-app-功能截圖)
7. [手部上色展示](#7-手部上色展示)
8. [個人校正介面展示](#8-個人校正介面展示)
9. [APK 與練習檔案下載](#9-apk-與練習檔案下載)
10. [Android Studio 建置教學](#10-android-studio-建置教學)
11. [離線練習網頁與兩分鐘示範](#11-離線練習網頁與兩分鐘示範)
12. [Galaxy S25 效能最佳化與測試流程](#12-galaxy-s25-效能最佳化與測試流程)
13. [測試結果與驗證分級](#13-測試結果與驗證分級)
14. [隱私保護與完全離線設計](#14-隱私保護與完全離線設計)
15. [系統限制](#15-系統限制)
16. [版本更新紀錄](#16-版本更新紀錄)
17. [未來開發方向](#17-未來開發方向)
18. [第 24 屆育秀盃作品資訊](#18-第-24-屆育秀盃作品資訊)

---

## 1. 專案簡介與開發動機

現代家電（洗衣機、微波爐、電磁爐等）普遍採用平面玻璃電容式觸控面板，少了實體按鍵的凹凸觸覺邊界，使視障者與高齡使用者面臨三個核心痛點：

1. **接觸前缺少觸覺線索**：平面面板沒有可摸索的邊緣，一旦試探性觸碰便可能直接觸發誤按。
2. **移動時手與手機都在動**：食指靠近按鍵時會遮擋印刷文字，而持機手部晃動或傾斜會讓原本掃描到的按鍵座標偏移，單鏡頭斜拍更會因手指懸空高度產生視差（`e ≈ h × tan θ`）。
3. **接觸後變化未必代表成功**：倒數時間跳動、指示燈變化或誤按相鄰選項都會改變畫面；若沒有保守的狀態核對與拒絕放行機制，使用者難以判斷是否已正確切換。

**指界 FormoTouch**（Package：`com.formotouch.app`）以繁體中文家電面板為起點，嘗試在不改裝家電、不貼人工定位標記、不依賴雲端網路的前提下，將**面板定位、手部追蹤、視差補償、不確定性閘控與事後狀態核對**整合成可在 Android 手機離線運作的導引系統。

---

## 2. 視障者使用情境

以操作洗衣機切換至「快洗」為例：

1. **正面掃描面板**：使用者（或初學階段由同伴協助）讓手機鏡頭正對面板、移開手後點擊「掃描面板」，系統透過離線中文 OCR 辨識各個按鍵文字與輪廓，並避開高風險按鍵（如「取消」「電源」「加熱」「付款」等）。
2. **選擇目標並移動食指**：選擇「快洗」後，食指從下方進入鏡頭。系統依動態指節比例換算距離，提供四段式多模態導引：
   - **遠距（> 8 cm）**：簡短四向語音（往左／往右／往上／往下，節流 ≥ 0.7 秒），無震動。
   - **中距（3–8 cm）**：短語音搭配低頻慢速提示音與輕震。
   - **近距（1–3 cm）**：停止長語音，提示音頻率與短震動隨距離拉近加速增強。
   - **鎖定（< 1 cm 且穩停 ≥ 0.4 秒）**：在安全容許半徑與視差不確定度範圍內穩停 400 毫秒後，發出「到了，請輕點」、確認音與雙震。
3. **不確定時立即暫停**：當面板定位中斷、食指出框、鄰近風險鍵、追蹤信心不足或斜角超出可補償條件時，系統立即暫停導引並提示調整；面板連續中斷 650 毫秒才播報語音，穩定恢復 1 秒後才允許下次提醒，避免雜訊干擾。
4. **移手後核對狀態**：點按並移開手部後，系統透過離線 OCR 重新辨識狀態列（「目前／狀態／已選」開頭文字），區分為**狀態吻合、偵測變化、無法確認、操作不符**四種結果，避免因無回饋而盲目重按。

---

## 3. 系統核心功能（v1.5.0）

以下功能均對應本儲存庫 `app/src/main/java/com/formotouch/app/` 實際程式碼實作：

| 分類 | 核心功能 | 對應模組 |
| --- | --- | --- |
| **離線辨識與面板幾何** | 1. 完全離線繁體中文 OCR 文字辨識（ML Kit Chinese v2）<br>2. 無人工定位標記之面板範圍辨識（可見區篩選、網格行列判斷）<br>3. 矩形、圓角矩形及文字正下方連續圓形按鍵輪廓辨識（`PanelLayout`）<br>4. 風險按鍵關鍵字偵測與防誤觸閘控（取消、停止、電源、付款、加熱等）<br>5. 操作前後四態 OCR 狀態文字核對（`Verification`） | `vision/PanelOcrScanner.kt`<br>`vision/PanelLayout.kt`<br>`model/FormoTouchModels.kt`<br>`guidance/Verification.kt` |
| **手部追蹤與加速** | 6. CameraX 720p 即時影像分析（`STRATEGY_KEEP_ONLY_LATEST`）<br>7. MediaPipe 21 點手部關節追蹤與食指尖（#8）／DIP（#7）／PIP（#6）定位<br>8. 半透明紫色手部輪廓上色與指尖標記（隱藏標記時仍保留手部色塊與目標框）<br>9. 短時域手指移動速度預測（預覽前推最多 32 ms、18 px，導引僅用實測位置）<br>10. 動態手部模型輸入解析度（預設 432 px，穩定大指節且連續 6 幀 > 26 ms 縮至 324 px）<br>11. CPU 與 GPU 推論效能比較與自動回退（預熱後各比 6 幀，GPU 較慢則回退 CPU） | `vision/DualTrackAnalyzer.kt`<br>`vision/HandTracker.kt`<br>`vision/HandMotion.kt`<br>`ui/components/HandTint.kt` |
| **多視角面板定位** | 12. OpenCV 雙向金字塔光流（PyrLK）、ORB 特徵配對與多視角 SIFT 寬角重定位<br>13. RANSAC 透視變換（Homography）與窄長單排按鍵部分仿射（AffinePartial2D）<br>14. 多視角面板記憶（一般裝置最多 4 個、Galaxy S25 最多 6 個校正視角，排除手部遮罩區域）<br>15. 面板遺失後先依感測器角度排序再自動重新定位，並以原始印刷標籤比對核對<br>16. Galaxy S25（`SM-S931`）專屬設定（540 px 面板比對寬度、獨立手部／面板多執行緒並行） | `vision/PanelTracker.kt`<br>`vision/PanelProjection.kt`<br>`vision/DualTrackAnalyzer.kt` |
| **視差補償與個人校正** | 17. 旋轉感測器相對掃描基準角度估計與面板法向量追蹤<br>18. 自動視差補償（軟體上限 48°，以估計落點中點導引、整段懸空區間落入安全區才鎖定；無補償資料時維持 14°／20° 限制）<br>19. 個人食指末節長度校正（10–28 mm，預設 16 mm）<br>20. 個人指尖懸空上限設定（10–35 mm，預設 20 mm）與本機儲存 | `sensor/TiltSensorMonitor.kt`<br>`guidance/Parallax.kt`<br>`guidance/DynamicScaleEstimator.kt`<br>`ui/components/Calibration.kt` |
| **多模態回饋與練習驗證** | 21. 四區段遲滯狀態機與語音方向導引（Android TTS）<br>22. 距離提示音（離線 WAV 雷達提示音與鎖定提示音）<br>23. 分段強度手機震動回饋<br>24. 免相機離線模擬練習模式（支援模擬傾斜、模擬指尖與四態核對）<br>25. 真機效能自動記錄（記憶體環狀保留最近 5,400 幀）、中位數與 P95 延遲統計<br>26. 效能 CSV 匯出（無影像、無文字、無手指座標）與離線 Python 分析腳本 | `guidance/GuidanceEngine.kt`<br>`guidance/FeedbackController.kt`<br>`vision/PracticePanel.kt`<br>`vision/PerformanceLog.kt`<br>`scripts/performance_report.py` |

---

## 4. 技術架構

### 技術棧

- **語言與介面**：Kotlin `2.0.21`、Jetpack Compose（BOM `2024.12.01`、Material 3 高對比大字無障礙介面）
- **相機與感測器**：CameraX `1.4.1`（Preview + ImageAnalysis）、Android Rotation Vector Sensor
- **電腦視覺與機器學習**：
  - Google ML Kit Text Recognition Chinese `16.0.1`（Bundled 離線繁體中文 OCR）
  - MediaPipe Tasks Vision `0.10.14`（`app/src/main/assets/hand_landmarker.task`）
  - OpenCV Android `4.10.0`（PyrLK 光流、ORB、SIFT、RANSAC Homography、Canny 輪廓偵測）
- **建置與工具**：Android Gradle Plugin `8.7.3`、`compileSdk = 35`、`minSdk = 29`、`targetSdk = 35`、Java 17

### 專案目錄結構

```text
FormoTouch/
├── app/
│   ├── build.gradle.kts                      # Android 應用建置設定（versionName 1.5.0, versionCode 6）
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml           # 移除 INTERNET / ACCESS_NETWORK_STATE 與遙測服務
│       │   ├── assets/hand_landmarker.task   # 離線 MediaPipe 21 點手部模型（7.8 MB）
│       │   ├── res/raw/                      # 離線提示音（beep_radar.wav, ding_lock.wav）
│       │   └── java/com/formotouch/app/
│       │       ├── guidance/                 # GuidanceEngine, Parallax, DynamicScaleEstimator, Verification, FeedbackController
│       │       ├── model/                    # FormoTouchModels, HighRiskKeywordMatcher
│       │       ├── sensor/                   # TiltSensorMonitor
│       │       ├── ui/                       # FormoTouchScreen, Calibration, HandTint, DebugOverlayCanvas, AccessibleControls
│       │       ├── viewmodel/                # FormoTouchViewModel
│       │       └── vision/                   # DualTrackAnalyzer, HandTracker, HandMotion, PanelTracker, PanelLayout, PanelOcrScanner, PanelProjection, PerformanceLog, PracticePanel
│       ├── test/                             # 6 個 Kotlin 單元測試檔（共 29 項測試）
│       └── androidTest/                      # PanelCameraTest.kt（14 項 Android 影像與介面測試）
├── output/
│   ├── Practice.html                         # 離線洗衣機練習與計時網頁
│   ├── HandTint-Preview.png                  # 手部半透明紫色上色元件輸出預覽
│   ├── Calibration-Preview.png               # 個人校正與測試對話框預覽
│   ├── SHA256.txt                            # 發布與交件檔案 SHA-256 校驗值
│   └── entry/                                # 第 24 屆育秀盃初賽企劃書、A3 海報與作品圖
├── scripts/
│   ├── download_assets.ps1                   # 下載手部模型與產生提示音腳本
│   ├── generate_audio_cues.py                # 離線 WAV 提示音產生器
│   ├── performance_report.py                 # 手機匯出效能 CSV 離線分析腳本
│   ├── make_entry.py / verify_entry.py       # 企劃書與圖檔排版與驗證腳本
│   ├── test_practice.cjs                     # 練習網頁邏輯驗證腳本
│   └── evidence/                             # Android 模擬器練習流程截圖
├── gradle/ & gradlew / gradlew.bat           # Gradle Wrapper 與版本目錄
└── README.md
```

---

## 5. 系統運作流程圖

```mermaid
flowchart TD
    A["開啟指界 FormoTouch"] --> B{"選擇模式"}
    B -->|"免相機先練習"| P["載入內建模擬洗衣機面板"]
    B -->|"開啟相機"| C["CameraX 720p 即時取景"]

    C --> D["正對面板並移開手 → 掃描面板"]
    D --> E["ML Kit 離線中文 OCR + OpenCV 輪廓分群"]
    E --> F["建立參考框、ORB 特徵與面板邊界"]
    P --> G["使用者選擇目標按鍵（自動排除高風險鍵）"]
    F --> G

    G --> H["DualTrackAnalyzer 雙軌並行處理"]
    H --> I["Fast Track：MediaPipe 21 點手部追蹤<br/>動態解析度 432/324px + 速度預覽前推"]
    H --> J["Panel Track：OpenCV 雙向光流 / 多視角記憶<br/>ORB & SIFT 重定位 + 原始標籤核對"]
    H --> K["TiltSensorMonitor 感測器相對角度與法向量"]

    I --> L["Parallax 視差補償與動態指節比例估算"]
    J --> L
    K --> L

    L --> M{"不確定性閘控檢查<br/>追蹤品質 / 視差區間 / 風險鍵鄰近"}
    M -->|"條件不足或遺失定位"| N["立即暫停導引並清空座標<br/>連續中斷 650ms 後語音提醒調整"]
    N --> H

    M -->|"通過閘控"| O["GuidanceEngine 四區段導引<br/>遠距語音 → 中距節奏 → 近距加速 → 穩停 400ms 鎖定"]
    O -->|"已鎖定，提示輕點"| Q["使用者點按並移開手部"]
    Q --> R["移手 450ms 後重新 OCR 狀態列核對"]
    R --> S["回報四態結果：<br/>狀態吻合 / 偵測變化 / 無法確認 / 操作不符"]
```

---

## 6. Android App 功能截圖

以下為 **Android 16 模擬器在飛航模式下** 執行練習路徑的實際畫面截圖（按鍵版面由練習模式提供，指尖位置與傾角由模擬輸入產生，文字由裝置端 ML Kit 離線 OCR 讀取）：

| 首頁入口 | 模擬面板載入與選鍵 | 遠距方向導引 |
| :---: | :---: | :---: |
| ![首頁](scripts/evidence/home.png) | ![練習選鍵](scripts/evidence/practice.png) | ![遠距導引](scripts/evidence/guide.png) |
| 提供「開啟相機」與「不用相機，先練習」雙入口 | 離線 OCR 辨識 6/6 按鍵並標示高風險鍵（取消） | 顯示方向箭頭、估計距離與指尖（#8／#7） |

| 穩定鎖定提示 | 傾角過斜閘控暫停 | 模擬點按後狀態核對 |
| :---: | :---: | :---: |
| ![穩定鎖定](scripts/evidence/lock.png) | ![傾角暫停](scripts/evidence/pause.png) | ![狀態核對](scripts/evidence/result.png) |
| 穩停 0.4 秒後轉綠鎖定，提示「已對準」 | 模擬傾斜 27° 時立即隱藏箭頭並暫停放行 | 狀態由「目前待機」變為「目前快洗」，確認一致 |

---

## 7. 手部上色展示

偵測到手部時，App 依 MediaPipe 21 個手部關節座標在畫面上繪製**半透明紫色手部輪廓**，並於食指尖（#8）與末節關節（#7）標示定位圓點。即使關閉「顯示標記」，仍會保留手部紫色色塊與已選目標框，方便陪同者或測試者即時確認模型是否穩定看見手部；當啟用視差補償時，畫面會以白色空心小圓標示補償後的估計落點，紫色色塊仍緊貼實際手部位置。

> 紫色色塊僅代表手部模型偵測到手部輪廓，**不能單獨用來判斷按鍵是否可點按**。

<p align="center">
  <img src="output/HandTint-Preview.png" alt="半透明紫色手部上色預覽" width="420" />
</p>

*上圖為 `output/HandTint-Preview.png`：App 實際繪圖元件（`HandTint` + `DebugOverlayCanvas`）搭配模擬 21 點手部座標之輸出。*

---

## 8. 個人校正介面展示

在相機模式停止導引後，點擊上方「校正與測試」可開啟個人校正與效能統計視窗：

- **食指末節長度**：支援 `10–28 mm` 調整（預設 `16 mm`），請以尺量測食指最末端彎折處至指尖長度。
- **指尖懸空上限**：支援 `10–35 mm` 調整（預設 `20 mm`），填入靠近面板時可能離面板最遠的距離；不確定時建議保留預設值，低估懸空距離可能導致斜拍落點偏移。
- **即時效能摘要與匯出**：顯示本次相機測試累計幀數、手部推論中位數與 P95、分析到繪圖 P95、定位成功幀數與重新找回次數，並支援一鍵匯出效能 CSV 或清空紀錄。

<p align="center">
  <img src="output/Calibration-Preview.png" alt="個人校正與效能測試介面" width="320" />
</p>

*上圖為 `output/Calibration-Preview.png`：個人校正與效能測試介面預覽。*

---

## 9. APK 與練習檔案下載

APK 與大型打包檔案不直接存放於 Git 原始碼歷史中，請至本儲存庫的 **[GitHub Releases v1.5.0](https://github.com/Oumurice7540/FormoTouch/releases/tag/v1.5.0)** 下載：

| 檔案名稱 | 用途說明 | 檔案大小 | SHA-256（前 16 碼） | 下載連結 |
| --- | --- | ---: | --- | --- |
| `FormoTouch-ARM64.apk` | **主要 Android 真機測試包**（ARM64，適用 Galaxy S25 等 Android 10+ 手機；本機 debug 簽章，非商店發行版） | 128,006,498 bytes (~122.1 MB) | `cc1d1b1e525f4127…` | [下載 ARM64 APK](https://github.com/Oumurice7540/FormoTouch/releases/download/v1.5.0/FormoTouch-ARM64.apk) |
| `FormoTouch-Pilot.apk` | **跨架構測試包**（ARM64 + x86_64；x86_64 主要供電腦模擬器測試練習介面，無 x86_64 MediaPipe 手部原生庫） | 196,020,640 bytes (~186.9 MB) | `ee3261a81a200e0f…` | [下載 Pilot APK](https://github.com/Oumurice7540/FormoTouch/releases/download/v1.5.0/FormoTouch-Pilot.apk) |
| `Practice.html` | 離線洗衣機模擬練習與觀察員計時網頁 | 4,755 bytes | `84227bd2c87b13b6…` | [下載 Practice.html](https://github.com/Oumurice7540/FormoTouch/releases/download/v1.5.0/Practice.html) |
| `FormoTouch-Entry.zip` | 第 24 屆育秀盃初賽企劃書、A3 海報、作品圖與中英文說明五檔集合 | 4,494,159 bytes (~4.3 MB) | `eaf53abbff8ee88e…` | [下載 Entry ZIP](https://github.com/Oumurice7540/FormoTouch/releases/download/v1.5.0/FormoTouch-Entry.zip) |
| `SHA256.txt` | 原始檔案 SHA-256 校驗清單（完整值亦見 Release 說明與 [output/SHA256.txt](output/SHA256.txt)） | 709 bytes | `4dcd42feef48c17b…` | [下載 SHA256.txt](https://github.com/Oumurice7540/FormoTouch/releases/download/v1.5.0/SHA256.txt) |

> [!NOTE]
> `FormoTouch-ARM64.apk` 與 `FormoTouch-Pilot.apk` 皆以**本機 debug 簽章**封裝，僅供測試使用。安裝新版本時可直接覆蓋舊版。若需中文語音回饋，請確認手機系統已下載離線繁體中文 TTS 語音包。

---

## 10. Android Studio 建置教學

### 環境需求

- **JDK**：17 或 21（專案 `sourceCompatibility` / `targetCompatibility` / `jvmTarget` 為 Java 17）
- **Android Studio**：支援 AGP `8.7.3` 與 Kotlin `2.0.21` 之版本
- **Android SDK**：API 35（Android 15）
- **建置工具**：直接使用專案內建 Gradle Wrapper（`gradlew` / `gradlew.bat`）

### 步驟說明

1. **複製專案並開啟**
   ```bash
   git clone https://github.com/Oumurice7540/FormoTouch.git
   ```
   以 Android Studio 開啟專案根目錄，等待 Gradle Sync 完成（首次建置需下載相依套件；離線手部模型 `app/src/main/assets/hand_landmarker.task` 與提示音 `app/src/main/res/raw/*.wav` 已納入儲存庫，如需重新取得可參考 [scripts/download_assets.ps1](scripts/download_assets.ps1)）。

2. **設定本機 SDK 路徑**
   Android Studio 會自動產生 `local.properties`（已被 `.gitignore` 排除，請勿提交）。

3. **命令列建置、測試與 Lint 檢查**
   ```powershell
   # 建置僅含 ARM64 之手機測試包、執行單元測試與 Lint
   .\gradlew.bat -PphoneOnly testDebugUnitTest assembleDebug lintDebug

   # 不加 -PphoneOnly 可建置同時含 ARM64 與 x86_64 練習路徑的測試包
   .\gradlew.bat assembleDebug
   ```

4. **其他附屬工具驗證指令**
   ```powershell
   # 驗證離線練習網頁互動與計時邏輯（需 Node.js）
   node scripts/test_practice.cjs

   # 重新排版育秀盃企劃書與圖檔（從根目錄執行，需 ReportLab、PyMuPDF、Pillow、微軟正黑體與 Arial）
   python -X utf8 scripts/make_entry.py
   python -X utf8 scripts/verify_entry.py
   ```

---

## 11. 離線練習網頁與兩分鐘示範

### 兩分鐘快速體驗

1. **免相機練習模式（飛航模式適用）**
   - 安裝 `FormoTouch-ARM64.apk`，手機切至飛航模式後開啟指界，點選「不用相機，先練習」（不需授權相機）。
   - 選擇「快洗」，開啟「顯示標記」，觀察目標框與導引方向。
   - 點選「模擬傾斜」檢查 27° 時方向箭頭消失並進入閘控暫停，再點「模擬回正」。
   - 點擊面板移動模擬指尖或點「移到目標」，穩停 0.4 秒鎖定後按「模擬點按並核對」，觀察狀態由「目前待機」變更為「目前快洗」。
2. **搭配練習網頁進行鏡頭追蹤練習**
   - 在電腦或平板以瀏覽器直接開啟 [output/Practice.html](output/Practice.html)（若先前已開啟舊版網頁，請先下載需保留的 CSV 再重新整理）。
   - 手機切回相機模式並授予相機權限，先**正對面板**讓外框與全部按鍵文字入鏡，移開手後按「掃描面板」，確認辨識清單一致後選擇「快洗」。
   - 食指從下方靠近，觀察紫色手部上色、方向導引與斜拍視差補償；對準後點一下並將整隻手移開，等待狀態文字核對。
   - 若螢幕反光嚴重、按鍵框漂移或無法確認結果，請立即停止並重新取景，勿直接重按。

### 練習網頁觀察員計時與分組欄位

[output/Practice.html](output/Practice.html) 內建離線實驗計時與 CSV 匯出功能（操作計時 CSV 欄位與手機效能 CSV 不同，請於重新整理前下載）：

- 由觀察員選定目標按鍵與組別後按「開始計時」，系統記錄至第一次點按之耗時與點擊相對位置；按「回到待機」可記錄為中止（`abort`）。
- 組別欄位僅作紀錄標記，不會控制 App 行為：
  - **A**：無輔助（不開導引）
  - **B**：掃描後僅朗讀文字
  - **C**：無閘控指尖導引比較版（目前尚未開放）
  - **D**：現有完整導引（含定位與傾角閘控）
- 錯誤放行須另由觀察員記錄放行時刻與實際落點，不可僅由首按錯誤反推。

---

## 12. Galaxy S25 效能最佳化與測試流程

### 1.5.0 版相機與 S25 專屬最佳化

- **雙軌多執行緒並行**：偵測到 `SM-S931` 系列（Galaxy S25）時，`DualTrackAnalyzer` 以獨立執行緒並行處理同一幀的手部推論與面板光流追蹤，手部預覽可優先更新，但導引計算仍嚴格使用同幀同步資料。
- **更高面板比對解析度與多視角記憶**：一般裝置以 `432 px` 寬度比對面板並最多保留 `4` 個校正視角；Galaxy S25 以 `540 px` 寬度比對，並最多保留 `6` 個校正視角（僅保存手部遮罩以外的特徵點）。
- **GPU／CPU 自動比較**：手部追蹤在專用執行緒試用 MediaPipe GPU Delegate，預熱後比較 CPU 與 GPU 各 6 幀推論耗時，若 GPU 較慢或裝置不支援則自動回退 CPU（屬於不同影格的短期比較，下方診斷區可查看目前使用的處理器與單幀耗時）。
- **動態手部輸入解析度與預覽前推**：手部模型預設以 `432 px` 寬搜尋；當手部清楚、指節夠大且連續 6 幀超過 `26 ms` 時縮至 `324 px`，手變小、追蹤不穩或消失時立即恢復 `432 px`。手指同向穩定移動時，畫面預覽最多前推 `32 ms`（上限 `18 px`），靠近目標、停住或轉向即取消；導引與鎖定一律採用實際量測座標。
- **嚴格當幀驗證**：前一幀姿態僅用於校正搜尋視角，每一幀都必須重新通過雙向光流或 ORB／SIFT 特徵配對與原始文字標籤比對；大幅移動移開再移回時，優先以感測器法向量挑選最接近視角找回面板。

### 真機效能測試與 CSV 分析方式

1. 於相機模式停止導引，開啟「校正與測試」，設定個人食指末節長度與懸空上限後按「儲存校正」，並清空本次紀錄。
2. 以電腦或平板開啟 `Practice.html`（勿對運轉中家電按鍵），正面掃描一次並選「快洗」，左右移動食指並停住；接著將手機緩慢轉至約 `20°`、`35°`、`40°`，再轉回先前角度，觀察狀態顯示「多角度追蹤」或「多角度找回」。
3. 按「停止」後開啟「校正與測試」，檢視中位數、P95、定位可用幀數與找回次數，並點「匯出效能 CSV」存至手機下載資料夾（開啟系統檔案選擇器會中止當前掃描）。
4. 將匯出的 CSV 複製到電腦，使用無額外相依的 Python 腳本離線產生統計摘要（支援多檔）：
   ```powershell
   python -X utf8 scripts/performance_report.py "檔案路徑.csv"
   ```

> **欄位計時定義提醒**：
> - `first_draw_ms`：自 CameraX `analyze()` 函式開始計時至 App 首次繪製該幀，**未計入**感光元件曝光、CameraX 交付前等待及螢幕最終顯示延遲。
> - `panel_ms`：已扣除等待手部推論的時間（各階段可重疊執行）。
> - **定位可用率僅代表演算法通過幾何與標籤檢查的比例，不能等同於實際點按命中率。**

---

## 13. 測試結果與驗證分級

本專案嚴格區分各項測試環境與資料來源，避免混淆模擬結果與真機表現：

### 1. 本機 Kotlin 單元測試（JVM）

- **29 / 29 項單元測試通過**（涵蓋座標轉換、動態指節比例估算、四區段導引與閘控狀態機、視差補償、手部動態解析度與速度預測、四態文字核對等 6 個測試套件）。
- **Android Lint**：`0 errors`、`63 warnings`（主要為相依套件版本、地區格式、資源與裝置相容性提醒）。

### 2. Android 模擬器測試（Android 16 x86_64，飛航模式）

- **14 / 14 項 Android 影像與介面測試通過**（`app/src/androidTest/java/com/formotouch/app/PanelCameraTest.kt`，使用飛航模式值 1）。
- 使用 `FormoTouch-Pilot.apk` 實跑練習路徑：離線 ML Kit OCR 讀出內建練習面板 6 / 6 鍵名，WebView 載入實際 `Practice.html` 亦讀出全部 6 個鍵名與 6 個按鍵輪廓；並驗證多餘背景文字過濾、無框網格判斷、文字下方圓形按鍵辨識、失去畫面／只剩空白按鍵時暫停、重回不同角度恢復，以及顯示／隱藏標記時手掌與指尖繪製行為。
- 另以模擬相機阻塞面板工作，驗證手部預覽更新不需等待面板執行緒排隊。
- *說明*：模擬器測試的相機畫面由合成影像或測試圖提供，手部座標由測試注入；x86_64 模擬器無此版 MediaPipe 原生手部函式庫。執行 `androidTest` 需於模擬器 App cache 放置 `old-panel.png`、`4211.jpg`、`4213.jpg` 與新版 `Practice.html`，否則對應測試會自動略過。

### 3. 合成影像測試（720 × 1280 透視／旋轉／遮擋／模糊基準）

所有組別均要求六個按鍵中心投影誤差皆 **< 8 像素**：

| 測試項目 | Galaxy S25 設定（540 px） | 標準設定（432 px） | 備註 |
| --- | :---: | :---: | --- |
| 連續轉角透視與旋轉（無手） | **33 / 33 通過** | **33 / 33 通過** | 1.2 版僅 13 / 33 通過；1.5 版各保留 4 個新視角 |
| 連續轉角透視與旋轉（手部遮擋） | **33 / 33 通過** | **33 / 33 通過** | 1.2 版僅 13 / 33 通過；1.5 版各保留 4 個新視角 |
| 平移、縮放、模糊與移動手部 | **75 / 75 通過** | **75 / 75 通過** | — |
| 窄長單排按鍵 | **11 / 11 通過** | **11 / 11 通過** | 採較少參數部分仿射估計 |
| 原截圖遮去頂部圖案（清楚／模糊） | **15 / 15（各組）** | **15 / 15（各組）** | 清楚與模糊各 15 張 |

### 4. 使用者提供之實機截圖測試

- 以 Galaxy S25 正面與 **40.6° 斜拍**截圖之相機區域進行重定位比對（手動標記下方四個可見按鍵初始框與預期中心）：
  - 斜拍重新定位成功取得 **67 個幾何配對內點**，四個按鍵中心誤差約 **0.27 至 0.81 像素**。
  - 連續三次重播同張斜拍圖皆可穩定定位；插入空白影格時立即停用座標，重回斜拍圖後可從已存視角成功恢復。
- *說明*：此項測試使用靜態截圖區域，未使用真實手部或即時感測器串流。

### 5. Galaxy S25 實體手機測試現況

> [!IMPORTANT]
> **目前尚未取得 v1.5.0 最新版於 Galaxy S25（SM-S931 系列）真機上的完整效能紀錄與真人操作資料。**
> 因此本版本**不宣稱**已於真機達成 30 FPS、10 ms 延遲或真實家電 100% 點按命中率；實機相機取景、震動、TalkBack、中文語音播報、真實視差誤差、真機耗時與真實洗衣機命中率均待實測補齊。

---

## 14. 隱私保護與完全離線設計

- **系統層級零網路權限**：[AndroidManifest.xml](app/src/main/AndroidManifest.xml) 以 `tools:node="remove"` 強制移除第三方 AAR 傳遞之 `android.permission.INTERNET`、`android.permission.ACCESS_NETWORK_STATE` 以及 ML Kit `datatransport` 背景遙測服務，且停用 `android:allowBackup="false"`（尚未進行實機網路封包側錄驗證）。
- **僅存於本次掃描的暫存影像**：多視角校正影像僅暫存於 App 記憶體中，切換模式、重新掃描或離開 App 即釋放清除，不會寫入相簿或上傳雲端。
- **匿名化效能紀錄**：`PerformanceLog` 僅在記憶體保留最近 5,400 幀數值 diagnostics（相對時間、CPU/GPU 後端、解析度、各階段耗時、殘差、傾角、導引區段與失敗碼），**不含任何相片、OCR 文字內容、按鍵名稱、手指座標、裝置識別碼或絕對時間**。

---

## 15. 系統限制

1. **單鏡頭無深度感測**：指節長（預設 1.6 cm）與懸空上限（預設 20 mm）為估算假設，初始掃描偏斜、不同手型、指節彎曲或手指抬過高皆會造成視差偏差。
2. **斜拍角度上限**：視差補償軟體設定上限為相對掃描基準 **48°**，實際可用角度仍受反光、遮擋與按鍵尺寸影響；缺乏補償所需感測器或平面資訊時，維持原本 **14° 警告／20° 暫停** 限制。單排按鍵在大角度下僅提供遠距方向，不放行鎖定。
3. **輪廓與純圖示限制**：面板與按鍵輪廓依邊緣與規則排列推估；沒有外框的按鍵將退回文字中心，純圖示、裝飾線條、LED 燈號、不規則面板或背景文字仍可能誤判。僅單一圓點不會推定為按鈕。
4. **風險詞黑名單侷限**：高風險按鍵依繁體中文關鍵字清單過濾，OCR 漏辨或未收錄之危險詞可能漏判，請勿用於實際付款、醫療、門禁或加熱裝置。
5. **事後核對侷限**：四態核對僅依預覽範圍內「目前／狀態／已選」開頭的 OCR 文字判定，尚未整合 LED 燈色、機台嗶聲、語音選鍵、個人家電記憶庫或多步連續任務。
6. **平台限制**：x86_64 模擬器不含此版 MediaPipe 原生手部函式庫，完整手部追蹤須於 ARM64 實機測試。

---

## 16. 版本更新紀錄

### v1.5.0（`versionCode 6`）

- 新增**多視角面板記憶與自動找回**（一般裝置最多 4 個、Galaxy S25 最多 6 個校正視角，手部遮罩區不加入新視角，搭配感測器角度排序與原始標籤核對）。
- 新增**雙向光流 + ORB + 多視角 SIFT 寬角重定位**與**窄長單排按鍵部分仿射估計**；連續轉角合成基準測試由 1.2 版的 `13/33` 提升至 `33/33`（無手與手部遮擋皆全數通過）。
- 新增**單鏡頭自適應視差補償**（上限 48°）與面板座標系方向換算。
- 新增**自動面板範圍與按鍵輪廓辨識**（支援矩形、圓角與文字正下方連續圓形按鈕）。
- 新增**半透明紫色 21 點手部輪廓上色**，隱藏標記時仍保留手部色塊與目標框。
- 新增**手部動態輸入解析度（432 ↔ 324 px）**、**短時域移動速度預覽前推**、**GPU／CPU 推論自動比較**與 **Galaxy S25 專屬多執行緒並行及 540 px 比對設定**。
- 新增**個人校正與測試視窗**（食指末節長度、懸空上限設定）、**5,400 幀記憶體效能記錄**、**P95 統計、CSV 匯出**及電腦端離線分析腳本 `scripts/performance_report.py`。
- 最佳化定位中斷提示防抖（立即停用座標，連續中斷 650 ms 才語音提醒，穩定恢復 1 秒後重設）。

### 早期初賽原型（v1.2 及之前）

- 完成 CameraX、離線 ML Kit 中文 OCR、MediaPipe 21 點手部追蹤、基礎 ORB + RANSAC 面板追蹤、四區段多模態導引、14°／20° 傾角閘控、高風險詞排除、移手後四態狀態核對與免相機練習模式。

---

## 17. 未來開發方向

依據本專案開發與驗證路線圖，後續工作重點包含：

1. **Galaxy S25 真機完整效能量測與調校**：補齊實機推論耗時、端到端延遲、TalkBack 相容性、語音與震動回饋、真實視差誤差及防漂移測試紀錄。
2. **四組交叉真人試驗**：以相同面板比較 A（無輔助）、B（文字朗讀）、C（無閘控導引）、D（完整定位與傾角閘控）四組，記錄首按命中率、耗時、誤觸、放棄與錯誤放行率，並於取得同意後邀請視障者參與測試。
3. **進階無障礙能力擴充**：規劃加入本機家電型號記憶庫（由使用者自主選擇儲存與刪除）、離線語音選鍵、純圖示按鍵辨識模型，以及更多樣化實機面板驗證。

---

## 18. 第 24 屆育秀盃作品資訊

- **參賽項目**：第 24 屆育秀盃創意獎 — 數位應用類
- **作品名稱**：指界 FormoTouch｜離線自適應無障礙觸控導引系統
- **初賽交件素材**（位於 `output/entry/`，亦打包於 Release 資產 `FormoTouch-Entry.zip`）：
  - [output/entry/FormoTouch.pdf](output/entry/FormoTouch.pdf)：10 頁初賽企劃書（初賽企劃書保留原版驗證數據，若更新實測資料請同步更新第 8 頁與驗證腳本）
  - [output/entry/Poster.jpg](output/entry/Poster.jpg)：直式 A3 作品海報（300 DPI）
  - [output/entry/01-Interface.jpg](output/entry/01-Interface.jpg)：互動與閘控對照作品圖
  - [output/entry/02-System.jpg](output/entry/02-System.jpg)：系統架構與四態核對作品圖
  - [output/entry/FormoTouch.txt](output/entry/FormoTouch.txt)：中英文作品簡介
- **可編輯排版來源**：[scripts/make_entry.py](scripts/make_entry.py) 與 [scripts/verify_entry.py](scripts/verify_entry.py)
- **官方資訊提醒**：交件格式係依[第 24 屆育秀盃說明](https://award.ysed.org.tw/download_file/4)規劃，初賽截止日期為 2026 年 12 月 31 日 23:59，請以官方網站最新公告為準，並於正式繳件前自行核實隊員、競賽編號與相關聲明欄位。

| A3 作品海報 | 互動與閘控對照圖 | 系統架構與核對圖 |
| :---: | :---: | :---: |
| ![Poster](output/entry/Poster.jpg) | ![Interface](output/entry/01-Interface.jpg) | ![System](output/entry/02-System.jpg) |
