<div align="center">

<img src="docs/images/hero.jpg" width="300" alt="流水听读" />

# 流水听读 · FlowRead

**把英文文章，读成自己的声音。**

导入一篇文章，逐句听标准发音，再开口跟读——读对的词变绿，读错的词变红，
准确率实时算出来；每天读了多少、读得怎么样，都沉淀成你的「足迹」。
电脑上的 TXT 也能批量导入：手机可以直接多选文件，或在同一 Wi-Fi 下用浏览器远程管理。

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Room](https://img.shields.io/badge/Room-2.6.1-6DB33F)
![ML Kit](https://img.shields.io/badge/ML%20Kit-Translate-FF6F00?logo=google&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-yellow.svg)

</div>

---

## 目录

- [功能特性](#功能特性)
- [界面速览](#界面速览)
- [一次跟读的完整流程](#一次跟读的完整流程)
- [续读与跳句](#续读与跳句)
- [批量导入与远程管理](#批量导入与远程管理)
- [评分是怎么算的](#评分是怎么算的)
- [阅读足迹](#阅读足迹)
- [工程实现](#工程实现)
- [技术栈](#技术栈)
- [项目结构](#项目结构)
- [构建与运行](#构建与运行)
- [测试](#测试)
- [宣传片](#宣传片)
- [Roadmap](#roadmap)
- [版本记录](#版本记录)
- [许可证](#许可证)

## 功能特性

| 模块 | 能力 |
| --- | --- |
| **导入** | 从文件选择 `.txt`，或直接粘贴文本；支持一次选择多个 TXT 批量导入；标题可自动取正文首行 |
| **文本编码** | 自动识别 UTF-8（含 BOM）、UTF-16 与 GBK/GB18030，老中文 TXT 不乱码 |
| **自动分句** | 识别 `Dr.`、`U.S.`、`3.14` 等缩写与小数，空行分段；中英文句号、问号、感叹号、分号断句，逗号与顿号保留 |
| **中英对照** | ML Kit 端上翻译，逐句生成中文译文，可手动修改 |
| **标准发音** | Android 系统 TTS，美式英语，支持 0.6×–1.4× 语速 |
| **自动跟读** | 每句朗读结束自动打开麦克风（可在设置关闭），支持点击话筒立即抢读 |
| **整句录制再识别** | 麦克风打开后先把整句完整录下来，点话筒或安静 5 秒才结束，再离线识别；长句不会说到一半被打断重来 |
| **续读进度** | 每篇文章单独记住读到的句子，退出或关掉应用后再进来，从上次位置继续 |
| **紧凑阅读界面** | 英文 18sp、译文 14sp，只显示当前跟读句，减少干扰更专注；底部只保留回放、录音、下一句三个圆形按钮，进行中变绿、空闲时变灰 |
| **大文件导入** | TXT 在后台流式读取并识别编码，读取、分句、翻译、保存都有进度；超过 20 MB 会提示拆分，不会把整本书塞进编辑框 |
| **跳句** | 点顶部「第 N 句」或列表按钮，输入序号或滑动列表，跳到任意句子开始跟读 |
| **离线识别** | 整段录音交给内置 Vosk 英文模型，不依赖系统语音服务，识别稳定且不上传音频 |
| **逐词评分** | 目标句与识别结果做 LCS 对齐，逐词标绿/标红，给出准确率与读对词数 |
| **兜底输入** | 识别不准时可手动输入刚读的句子，走同一套评分逻辑 |
| **整篇完成** | 完成后给出平均准确率、完成句数，可再读整篇 |
| **图书馆** | 按月分组列表、月历视图、已读标记、编辑与删除；多选后一次删除多篇；按创建时间排序 |
| **远程管理** | 设置中开启后在本机监听 8765 端口，同一局域网的浏览器可批量导入 TXT、粘贴正文创建文章、勾选删除文章；地址自带随机访问密钥 |
| **足迹统计** | 今日篇数/次数/句数/准确率、连续天数、近 7/30 天曲线、日历、当日明细、文章累计 |
| **隐私** | 文章与记录全部存本地 Room；翻译与语音识别都在设备上完成；无账号、无云端 |

## 界面速览

<table>
  <tr>
    <td align="center"><img src="docs/images/home-list.jpg" width="230" /><br/><sub><b>按月列表</b> · 文章、句数、已读状态</sub></td>
    <td align="center"><img src="docs/images/home-calendar.jpg" width="230" /><br/><sub><b>日历</b> · 按日期回看当天文章</sub></td>
    <td align="center"><img src="docs/images/stats.jpg" width="230" /><br/><sub><b>足迹</b> · 今日数据与进步曲线</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/reader-speak.jpg" width="230" /><br/><sub><b>先听</b> · 标准发音逐句播放</sub></td>
    <td align="center"><img src="docs/images/reader-listen.jpg" width="230" /><br/><sub><b>再读</b> · 自动开麦、整句录音</sub></td>
    <td align="center"><img src="docs/images/score.jpg" width="230" /><br/><sub><b>评分</b> · 读对变绿、读错变红</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/done.jpg" width="230" /><br/><sub><b>完成</b> · 整篇平均准确率</sub></td>
    <td align="center"><img src="docs/images/import.jpg" width="230" /><br/><sub><b>导入</b> · 文件或粘贴，自动翻译</sub></td>
    <td align="center"><img src="docs/images/settings.jpg" width="230" /><br/><sub><b>设置</b> · 自动开麦、语速、语音服务</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/home-multi-select.jpg" width="230" /><br/><sub><b>批量删除</b> · 多选文章一次清理</sub></td>
    <td align="center"><img src="docs/images/remote-settings.jpg" width="230" /><br/><sub><b>远程管理</b> · 局域网地址与密钥</sub></td>
    <td align="center"><img src="docs/images/remote-admin.jpg" width="230" /><br/><sub><b>电脑端</b> · 导入、创建与删除</sub></td>
  </tr>
</table>

## 一次跟读的完整流程

```mermaid
flowchart LR
    A["导入 .txt / 粘贴"] --> B["自动分句"]
    B --> C["ML Kit 逐句翻译"]
    C --> D["TTS 朗读当前句"]
    D --> E["自动开麦 + 整句录音"]
    E --> E2["离线识别整段录音"]
    E2 --> F["逐词对齐与评分"]
    F --> G{"还有下一句？"}
    G -- 是 --> H["下一句 / 重读"]
    H --> D
    G -- 否 --> I["完成页：平均准确率"]
    I --> J["写入 reading_sessions"]
```

每句都遵循 **听 → 读 → 评** 的循环：

1. **听**：TTS 朗读英文，句子卡片同时展示英文原文与中文译文；
2. **读**：朗读结束约 200ms 后自动开麦（等待扬声器尾音收干净，避免把自己的声音录进去），
   右上角显示「录音中」和实时音量条，整句会被完整录下来，中途换气、停顿都不会打断录音；
3. **评**：点话筒立即结束，或连续 5 秒没有检测到声音后自动结束；随后显示「识别中」，
   由内置离线模型识别整段录音，再逐词比对，命中词绿色、漏读/读错词红色，句子下方显示准确率、
   读对词数与识别原文；底部回放、录音、下一句三个图标按钮即可继续；
4. 最后一句评分后点击「完成」，得到整篇平均准确率。

> 如果环境嘈杂或口音导致识别失败，可点右上角的键盘图标，输入刚才读的句子，
> 同样会逐词着色并计算准确率。

## 续读与跳句

<img src="docs/images/jump-sentence.jpg" width="300" align="right" />

长文章不必每次从头读：

- 每篇文章单独记录 `lastPosition`。跳句、评分、返回列表、切到后台时都会写入，
  下次打开同一篇，直接从上次那一句继续；
- 点顶部的「第 N 句」或列表图标打开句子面板，当前句会高亮并自动滚动到可见位置；
- 输入任意序号（比如 `1536`）点「跳转」，或直接点列表里的句子，就会从该句重新朗读；
- 文章被编辑、句子变少时，旧位置会自动校正到有效范围，不会越界。

## 批量导入与远程管理

<img src="docs/images/remote-settings.jpg" width="280" align="right" />

TXT 可以一篇篇导入，也可以一次放进来一批：

- **手机批量导入**：首页右上角的「批量导入 TXT」按钮可一次选择多个文件，
  应用在后台流式读取、自动识别编码、分句、逐句翻译并保存；导入过程中显示
  「读取 → 分句 → 翻译 → 保存」的当前阶段和进度条，成功与失败数量在结束后汇总；
- **大文件更稳**：读取按块进行，不会把几十 MB 一次性读成多个副本；单个文件上限 20 MB，
  超过时会提示先拆分，而不是闪退；在编辑页导入大文件时会自动改为后台导入，
  完成后直接打开阅读页，不会把整本书塞进文本框；
- **长文翻译预算**：超长文章只翻译前 50,000 个字符，避免几万句逐句调用 ML Kit 让导入无限变慢；
  其余句子保留英文，可在阅读页点击译文逐句补充；
- **手机批量删除**：点「多选文章」进入多选模式，可全选或逐篇勾选，
  确认后一次删除多篇，删除前会二次确认。

文件放在电脑上时，不需要数据线：

1. 在「设置 → 远程管理」打开开关，手机开始监听 `8765` 端口；
2. 在同一 Wi-Fi 的电脑或平板浏览器里打开设置页显示的地址（地址自带访问密钥）；
3. 在页面上选择或拖入多个 TXT 批量导入；也可以像手机里的导入页一样，
   在「创建文章」里填标题（可留空，默认取正文第一句）、粘贴正文，
   由应用自动分句、逐句翻译并保存；
4. 在文章库里勾选后批量删除，或点单篇的「删除」。

<img src="docs/images/remote-admin.jpg" width="720" alt="远程管理页面" />

远程管理只在开关打开时运行：关闭开关会立即停止监听，App 被系统清理后也会停止。
首次开启时生成随机访问密钥，页面加载后写入 HttpOnly Cookie，之后的接口请求都要求该密钥；
建议只在可信的家庭或办公网络中使用。

## 评分是怎么算的

<img src="docs/images/score-detail.jpg" width="300" align="right" />

评分不是简单的字符串相等，而是尽量接近「人耳听到的内容」：

1. **归一化**：转小写、去标点；展开缩写（`don't → do not`、`I'm → i am`）、
   拆分连字符单词（`well-known → well known`）；
2. **LCS 对齐**：把目标句与识别结果看作词序列，求最长公共子序列，
   保证词序一致，多读/漏读不会让后面全部错位；
3. **小容错**：长度不足 5 的词必须完全一致；5–8 个字母允许 1 个编辑距离，
   9 个字母以上允许 2 个，吸收单复数、连读带来的轻微识别误差；
4. **准确率**：`读对词数 / 目标词数 × 100%`，四舍五入到整数。

以截图为例：目标句有 10 个词，识别成 `…by the door.`，
`window` 与 `door` 差异超出容错，被判错——**9 / 10 = 90%**，
`window` 标红，其余词标绿。

## 阅读足迹

足迹数据来自每次跟读写入的 `reading_sessions`：

- **今日卡片**：篇数、朗读次数、句子数、平均准确率，以及连续打卡天数；
- **进步曲线**：近 7 天 / 近 30 天切换，可看「朗读篇数」或「平均准确率」；
- **月历**：有记录的日期打点，颜色按当天平均准确率分级（≥90% / 70–89% / <70%）；
- **当日明细**：每篇文章的完成句数、读对词数与准确率；
- **文章累计**：所有文章的累计朗读次数与平均分。

`reading_sessions` 刻意做了反范式（存文章标题、句子与词数统计）且不设外键，
这样删除文章后，历史足迹仍然保留。

## 工程实现

- **无回声自动开麦**：`UtteranceProgressListener.onDone` 之后轮询 `AudioManager.isMusicActive`，
  等扬声器真正静音再起麦克风，实测收尾约 200ms，避免 TTS 尾音被 ASR 当成用户朗读。
- **先录音、再识别**：`VoiceRecorder` 用 `AudioRecord` 以 16kHz 单声道 PCM16 连续缓冲，
  每 100ms 一块计算 RMS 驱动音量条；整句说完（点话筒或连续安静 5 秒）后，
  才把完整录音交给内置 Vosk 模型离线转写。识别引擎不再持有麦克风，
  中途停顿不会被当成句尾，也不会出现同一句被从头识别两遍；
- **安静 5 秒才结束**：`SilenceTracker` 直接根据录音块的 RMS 判断是否有人声；
  只要还在读，截止时间就不断后移，连续 5 秒真的没有声音才结束录音，点击话筒则立即结束；
- **离线识别模型**：`OfflineAsr` 首次使用时把 `assets/model-en-us` 复制到应用私有目录
  （`StorageService` 按模型内的 `uuid` 做版本管理），每次阅读会话只加载一次，
  离开阅读页时释放；识别在后台线程串行执行，不阻塞 UI；
- **录音上限**：单次录音最长 90 秒（约 2.8MB 内存），避免忘记关麦时无限增长；
- **评分与展示分离**：`TextComparer` 输出带 `matched` 标记的 token 列表，
  UI 只负责按 token 着色，准确率、满分句判断都由纯函数完成，方便单元测试。
- **会话写入防竞态**：客户端预生成行 id，写入串行化，避免快速连点「下一句」产生重复会话。
- **续读定位**：文章表新增 `lastPosition`，跳句、评分、离开页面与切到后台时都会串行写入；
  再次打开时用 `resumeIndex` 校正到有效句号（文章被编辑变短也不会越界），数据库升级到 v3，
  老数据默认从第 1 句开始。
- **无第三方依赖的局域网服务**：`RemoteAdminServer` 直接用 `ServerSocket` 监听 8765 端口，
  自己解析 HTTP 请求、multipart 上传和 JSON；页面是内置的轻量 HTML，
  通过同源 `fetch` 调用 `/api/articles`、`/api/import`、`/api/create`、`/api/delete`，
  访问密钥以 HttpOnly Cookie 校验，关闭开关时直接关闭监听套接字。
- **统一导入管线**：`ArticleImporter` 把「分句 → 逐句翻译 → 落库」抽成一条流程，
  编辑页、手机批量导入和远程管理共用，并通过回调上报分句/翻译/保存进度；
  ML Kit 翻译串行执行，避免两个导入同时抢占模型。
- **流式读文件**：`TextFileReader` 先读 1MB 探测 BOM 与 UTF-8/GB18030，再用
  `InputStreamReader` 分块解码，不再调用 `readBytes()` 复制整本书；读取时上报已读字节，
  超过 20MB 在读完前就抛出可读的中文错误。
- **编辑框保护**：编辑页只在内容不超过约 20 万字符（约 400KB）时放进 `OutlinedTextField`；
  更大的文件直接走后台导入，完成后跳转阅读页，避免 Compose 文本布局把内存撑爆。
- **首页列表不加载全文**：`ArticleListRow` 只查询 id、标题、前 200 字符预览和统计字段，
  文章正文只在打开阅读页时按需读取；否则一篇几十 MB 的文章会让首页每次刷新都复制全文。
- **阅读与编辑也不整篇复制**：阅读页只查询标题、续读位置和句子，不读文章正文；
  编辑页先查 `length(content)`，超过 20 万字符就直接拒绝打开，不会先把几十 MB
  正文读进内存再判断。
- **端上翻译**：ML Kit Translate 首次使用时下载约 30MB 模型，之后离线可用；译文逐句落库。
- **数据库迁移**：Room v3，`MIGRATION_2_3` 增加 `lastPosition`；文章删除级联清理句子。
- **系统能力适配**：Android 11+ 包可见性要求在 manifest 中声明 TTS 查询；
  麦克风权限按需申请，未授权时仍可听读。语音识别使用内置离线模型，无需系统识别服务。

## 技术栈

| 层 | 选型 |
| --- | --- |
| 语言 / UI | Kotlin 2.0.21 · Jetpack Compose（BOM 2024.12.01）· Material 3 |
| 导航 | Navigation Compose 2.8.5（单 Activity） |
| 本地存储 | Room 2.6.1（KSP）· DataStore Preferences 1.1.1 |
| 语音合成 | Android `TextToSpeech`（系统引擎，建议安装 Google 文字转语音） |
| 语音识别 | Vosk 0.3.47 离线识别（内置 `vosk-model-small-en-us-0.15`，约 41MB 压缩 / 71MB 解压） |
| 翻译 | ML Kit Translate 17.0.3（端上） |
| 远程管理 | 内置 `ServerSocket` HTTP 服务与 HTML 页面（无第三方依赖） |
| 构建 | AGP 8.7.3 · Gradle · JDK 17 |
| 兼容性 | minSdk 26（Android 8.0）· targetSdk 35 |

## 项目结构

```
app/src/main/java/com/flowread/app/
├── data/
│   ├── db/                 # Room 实体、DAO、数据库与迁移
│   ├── ArticleRepository.kt
│   ├── ArticleImporter.kt   # 分句 → 翻译 → 落库（带进度）
│   ├── TextFileReader.kt    # 流式读取、编码探测与大小上限
│   ├── ReadingStatsRepository.kt
│   └── SettingsRepository.kt
├── domain/
│   ├── SentenceSplitter.kt # 英文分句
│   ├── TextFileDecoder.kt  # UTF-8 / UTF-16 / GB18030 解码
│   ├── TextComparer.kt     # LCS 逐词对齐与准确率
│   ├── SilenceTracker.kt   # 停顿 5 秒才结束录音
│   ├── PcmAudio.kt         # 16kHz PCM16 时长、音量与字节转换
│   ├── ReadingProgress.kt  # 续读位置校正
│   ├── ReadingStats.kt     # 今日 / 7 天 / 30 天统计
│   └── AppSettings.kt
├── speech/                 # TTS、录音与 Vosk 离线识别
├── translate/              # ML Kit 翻译
├── remote/                 # 局域网管理服务与内置网页
├── ui/
│   ├── home/               # 列表 / 日历 / 足迹
│   ├── reader/             # 听读、跟读、评分、完成页
│   ├── editor/             # 导入与编辑
│   ├── stats/              # 统计卡片、柱状图、日历
│   ├── settings/
│   └── theme/              # 青绿色品牌主题
└── MainActivity.kt

app/src/test/               # 分句、评分、统计单元测试
docs/images/                # README 截图
promo/                      # 宣传片素材、渲染与合成脚本
```

## 构建与运行

**环境要求**：JDK 17+、Android SDK 35、一台 Android 8.0+ 设备（需要系统 TTS 朗读；语音识别模型已内置）。

```bash
# 运行单元测试并打包 Debug APK
./gradlew :app:testDebugUnitTest :app:assembleDebug

# 安装到已连接设备
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

首次使用建议：

1. 在系统设置中安装 **Google 文字转语音** 的英语语音数据；
2. 首次保存文章时保持联网，等待 ML Kit 下载约 30MB 翻译模型；
3. 打开 App → 「导入文章」→ 选择 `.txt` 或粘贴文本 → 保存 → 点「跟读」。
   英文识别模型已随安装包内置，首次进入阅读页会复制到应用私有目录，不需要联网下载。

## 测试

纯 Kotlin 单元测试覆盖四块核心逻辑：

- `SentenceSplitterTest`：缩写、小数、引号、段落换行等分句边界；
- `TextComparerTest`：漏词、多词、缩写展开、拼写容错与准确率；
- `SilenceTrackerTest` + `PcmAudioTest`：停顿计时、录音时长、音量计算与 PCM16 字节转换；
- `ReadingProgressTest`：续读位置保留、越界校正与空文章兜底；
- `ReadingStatsTest`：今日/7 天/30 天聚合、连续天数、按日分组；
- `TextFileDecoderTest`：UTF-8、BOM、GB18030 与 UTF-16 解码。

```bash
./gradlew :app:testDebugUnitTest
```

当前共 **50** 个用例，全部通过。

## 宣传片

30 秒竖屏宣传片（1080×1920），使用真机录屏 + PIL 合成包装 + ffmpeg 剪辑，
中文配音与字幕：

[▶ 查看宣传片 `promo/流水听读-宣发视频-竖屏.mp4`](promo/流水听读-宣发视频-竖屏.mp4)

<table>
  <tr>
    <td align="center"><img src="docs/images/promo-intro.jpg" width="200" /><br/><sub>开场</sub></td>
    <td align="center"><img src="docs/images/promo-score.jpg" width="200" /><br/><sub>逐词评分</sub></td>
    <td align="center"><img src="docs/images/promo-calendar.jpg" width="200" /><br/><sub>足迹日历</sub></td>
  </tr>
</table>

## Roadmap

- [ ] 生词本：一键收藏读错的词，支持复习
- [ ] 朗读录音回放，与标准发音对比
- [ ] 数据导出 / 导入备份
- [ ] 深色模式
- [ ] 更多目标语言与音色选择

## 版本记录

当前版本 **v0.3.0**。完整的版本差异与新功能说明见 [CHANGELOG.md](CHANGELOG.md)。

## 许可证

本项目采用 [MIT License](LICENSE) 开源。

离线识别使用 [Vosk](https://alphacephei.com/vosk/)（Apache License 2.0）及其
`vosk-model-small-en-us-0.15` 模型（Copyright 2020 Alpha Cephei Inc，Apache License 2.0），
模型文件位于 `app/src/main/assets/model-en-us/`。

---

<div align="center">
<sub>流水听读 · 看懂 ≠ 会说，读出来才算学会</sub>
</div>
