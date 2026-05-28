# 同声互译 (Real-Time Interpreter)

Android实时同声互译应用，支持中文、英语、俄语、阿拉伯语四种语言相互转换。

## 功能特性
- 🎙️ 实时语音识别（STT）
- 🔄 即时翻译（MyMemory API，免费）
- 🔊 翻译结果语音播报（TTS）
- 🔁 连续翻译模式（持续监听 → 翻译 → 朗读）
- ↔️ 一键互换语言方向
- 支持语言：中文、English、Русский、العربية

## 技术架构
| 组件 | 技术 |
|------|------|
| 语音识别 | Android SpeechRecognizer (Google) |
| 翻译引擎 | MyMemory API (免费，5000字/天) |
| 语音合成 | Android TextToSpeech |
| 网络请求 | OkHttp 4.x |
| 最低安卓版本 | Android 7.0 (API 24) |

## 构建步骤

### 环境要求
- Android Studio Hedgehog 或更高版本
- JDK 11+
- Android SDK 34

### 步骤
1. 用 Android Studio 打开此项目目录
2. 等待 Gradle 同步完成
3. 连接 Android 手机（开启 USB 调试）或启动模拟器
4. 点击 Run ▶ 即可安装运行

### 权限说明
应用需要以下权限（首次运行时会弹出授权）：
- `RECORD_AUDIO`：麦克风录音（语音识别必需）
- `INTERNET`：访问翻译API

## 升级翻译API（可选）
默认使用 MyMemory 免费API（每天5000字符额度）。
如需更高质量或更大额度，可替换为：

### Google Cloud Translation API
在 `MainActivity.kt` 的 `translateText()` 函数中替换URL：
```kotlin
val url = "https://translation.googleapis.com/language/translate/v2" +
    "?key=YOUR_API_KEY&q=$encodedText&source=${from.gcpCode}&target=${to.gcpCode}"
```

### DeepL API（欧洲语言效果更好）
```kotlin
val url = "https://api-free.deepl.com/v2/translate"
// POST: auth_key=YOUR_KEY&text=...&source_lang=...&target_lang=...
```

## 使用说明
1. 选择**源语言**（说话者的语言）和**目标语言**（翻译成的语言）
2. 点击蓝色**麦克风按钮**开始录音
3. 说话，系统会自动识别并翻译
4. 翻译完成后自动朗读译文
5. 点击**喇叭按钮**可重复朗读
6. 开启**连续翻译模式**后，每次说完会自动进入下一轮监听

## 注意事项
- 语音识别需要联网（使用Google语音服务）
- 部分国内设备可能需要安装 Google 应用才能使用 SpeechRecognizer
- TTS 阿拉伯语/俄语需设备已安装对应语言包
