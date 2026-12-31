# AGENTS.md — bdFun 开发与重构指南

> **这份文件是给谁看的**：任何在本仓库工作的 AI 编码助手（Codex / Claude / OpenCode / Cursor 等），以及新加入的人类协作者。
> **它解决什么问题**：AI 每次都是"失忆上岗"——不知道项目现状、不知道哪里不能碰、不知道团队约定的写法。这份文件就是它的**入职手册**。
> **怎么维护**：架构或约定变了，先改这份文件，再改代码。§10 是按领域整理的现行规则，**直接改对应条目，不要往文件末尾追加流水账**；过程记录写进 `docs/`，旧的检查点在 `docs/AGENTS_HISTORY.md`。

---

## 0. 三条铁律（如果只读一段，读这里）

1. **不许破坏现有体验。** 任何改动必须满足：能编译、能装机、能回滚。不确定就问，不要"顺手优化"。
2. **新代码必须分层；旧代码按 `docs/MIGRATION_TODO.md` 逐步搬，不在旧代码上继续加深耦合。**
3. **B 站接口的字段含义不许猜。** 拿不准就看真实返回、看 `docs/` 里的对齐文档，或问人。猜错字段名的代价是线上白屏。

---

## 1. 项目是什么

- **bdFun**：第三方哔哩哔哩 Android 客户端（非官方，仅学习研究）。
- **包名**：`com.aritxonly.bdfun`（debug 构建会自动加 `.debug` 后缀，两者可共存）。
- **技术栈**：Kotlin 2.4.21 + Jetpack Compose 1.12.2 + Miuix（HyperOS 风格组件库）+ OkHttp + Media3/ExoPlayer + Coil。
- **系统要求**：`minSdk 33` / `compileSdk 37` / JDK 21。
- **界面语言**：简体中文，文案直接写在 Kotlin 里（**历史现状，暂不引入 `strings.xml`**，见 §5）。

### 构建命令

```bash
# Windows
gradlew.bat :app:assembleDebug
gradlew.bat :app:testDebugUnitTest
gradlew.bat :danmaku-engine:test

# Linux / macOS
./gradlew :app:assembleDebug
```

**构建前必须知道的三件事**：

1. 本项目用**本地 Miuix 源码**参与 composite build。源码放在 `../miuix-src/miuix-45645854cd46c32275c5666e3aafa9980d8f104e`，或用环境变量 `MIUIX_SOURCE` 指定。也可运行 `python3 tools/setup-miuix.py` 准备 `.local/` 下的固定快照；找不到时回退到 Maven 依赖，但**版本必须对齐**（AGP 9.5.1 不能和别的 AGP 混用）。
2. 每次构建会把时间戳写进 `BuildConfig.BUILD_STAMP` 和 `versionName`，所以**每次构建产物的版本号都不同**，这是故意的，别当 bug 修。
3. 可以用 `-Ppkg=com.example.app` 覆盖包名做实验，不加时 debug 包名是 `com.aritxonly.bdfun.debug`。

---

## 2. 目录地图（当前）

| 模块 | 内容 |
|---|---|
| `:app` | Activity、`di/AppContainer`（依赖装配）、`playback/`（播放器平台装配）、`presentation/`（多数页面展示）、`feature/*/application`（未独立成模块的业务状态）、旧 `ui/` 与 `data/`（兼容入口，逐步清空） |
| `:feature:home`、`:feature:video` | 已独立的首页、视频页与播放器（`application` 状态 + `presentation` 展示） |
| `:core:model` / `:core:common` | 纯 Kotlin 模型、结果类型与格式化 |
| `:core:domain` | 仓储接口与纯策略函数，必须有 JVM 测试 |
| `:core:application` | 跨页面状态：会话、播放控制、播放队列、下载队列、推荐优化等 |
| `:core:navigation` | `Route` 契约 |
| `:infra:bili` | HTTP、签名、各业务 Api 分片、`dto` / `mapper`、仓储实现 |
| `:infra:storage` / `:infra:playback` / `:infra:cast` | 本地存储 / Media3 与后台播放 / 投屏协议 |
| `:TeakUI` | 设计系统：玻璃材质、页面骨架、导航、弹层、共用图标（即目标架构里的 `core:ui`） |
| `:danmaku-engine` | 弹幕解析与渲染引擎，按它的接口扩展 |
| `:tools:kotlin-audit`、`tools/` | 尺寸审计、依赖检查、固定 Miuix 快照等脚本，不进 APK |

- 很多文件的 `package` 仍是旧名 `com.aritxonly.bdfun.ui`，与目录不一致。这是搬迁时有意保留的，不要顺手改。
- `AppGraph` 只剩兼容转发，真正的实例在 `AppContainer`；新代码不要再从 `AppGraph` 取依赖。

---

## 3. 目标架构（重构完成后长这样）

完整论证见 **`docs/ARCHITECTURE_REVIEW.md`**；这里只给执行时需要的部分。

```
:app                   组装壳：路由表 + AppContainer(依赖注入) + 启动逻辑
feature:*              按业务切：home / video / dynamic / message / search /
                       space / library / live / settings / onboarding
                      每个内部四层：presentation → application → (domain)
core:model             实体与值对象（纯 Kotlin）
core:domain            仓储接口 + 纯业务策略（纯 Kotlin，无 Android/网络/JSON）
core:application       跨屏状态：Session、PlaybackController、DownloadQueue
core:navigation        路由契约（feature 之间不互相依赖）
core:common            结果类型、错误、日志、格式化
core:ui                = 现有 `:TeakUI` 模块的**目标称呼**；不重命名、不新建
infra:bili             HTTP、签名、Cookie、各业务 Api 分片、dto、mapper
infra:storage          设置(DataStore)、播放进度、下载缓存
infra:playback         ExoPlayer 适配、后台播放 Service、媒体通知、画中画
```

### 依赖规则（违反即打回）

| 规则 | 说明 |
|---|---|
| `presentation` **只能**依赖 `application` 与 `core:ui` | 不许出现 `api.xxx()`、不许 `import okhttp/org.json` |
| `application` **只能**依赖 `domain` 与 `core:model` | 不许出现 Compose 的 `@Composable` |
| `domain` **零依赖** | 不许出现 `import android.*` / `okhttp3` / `org.json` / `coil` |
| `infra` 实现 `domain` 的接口 | 只被 `:app` 在启动时装配，`feature` 看不见实现 |
| `feature` 之间禁止互相 `import` | 跨 feature 走 `core:navigation` 契约或 `core:application` 状态 |
| 完成标准 | 单文件 ≤ 400 行，单函数 ≤ 80 行，单函数参数 ≤ 12 个 |

> 上图是**目标**。还没独立的 `feature:*` 目前是 `:app` 里的 `feature/<名字>/application` 与 `presentation/<名字>`。
> `core:ui` 就是现有的 `:TeakUI`，不要新建第四个 UI 模块。
> 依赖方向和尺寸由 `checkLayering` 自动检查（含 Kotlin 语法树尺寸审计），不过就不能合。

### 迁移期的"双轨制"

新旧代码会并存一段时间，按下面办：

1. **新功能一律写在新位置**（feature/core/infra），不写进旧 `ui/`、`data/`；尽量用新文件，减少与上游的冲突。
2. **搬旧代码只做"搬迁"**：不改行为、不改逻辑、不顺手重命名。要改行为，另开一个任务。
3. **搬完就删旧文件**，不留 `XxxOld.kt` / 注释掉的副本 / 双写。
4. **一个 PR 只做一件事**，PR 描述里写任务编号（如 `P1-03`）。

---

## 4. 代码约定（从现有代码提炼，不是凭空规定）

| 项 | 约定 |
|---|---|
| 缩进 / 风格 | 4 空格；`kotlin.code.style=official`；项目**没有** ktlint/detekt 配置，别引入 |
| 注释 | **中文**，解释"为什么这么做"，不解释"这行在干嘛" |
| 可见性 | 模块内部优先 `internal`，只有跨模块契约才 `public` |
| Composable 命名 | 大写驼峰（`VideoGridCard`）；`@Composable` 只出现在 presentation 层 |
| 状态 | 新代码用**不可变 `UiState` + `StateFlow`**；`mutableStateOf` 只允许出现在 StateHolder 内部 |
| 错误处理 | 旧代码大量 `runCatching{}.getOrNull()`（历史写法，允许保留）；**新代码用显式 `Result<T, AppError>` 或领域错误类型** |
| 日志 | 用 `data/LogCollector.kt`（仅 debug 生效，内存 3000 行、文件 2MB 上限）；**禁止 `println`** |
| 依赖 | 版本锁在 `gradle/libs.versions.toml`；**新增依赖必须在 PR 里写明理由与替代方案评估** |
| 文案 | 中文硬编码（现状）。不要"顺手"迁移到 `strings.xml`，那是独立任务 |
| 网络 | 不要在主线程；`BiliApi` 内部已 `withContext(Dispatchers.IO)`，新代码沿用这个边界 |
| 线程 | 不要自己 `Thread{}`（少数历史代码除外）；用 coroutines |

---

## 5. 常见任务手册

### 5.1 新增一个 B 站接口

1. 先用真实请求确认路径、参数、返回字段（别猜）。
2. 落点：`infra:bili` 下对应分片（`VideoApi` / `CommentApi` / …）。
3. 写 `dto`（只描述 JSON 结构）+ `mapper`（转成 `core:model` 的实体）。
4. 在 `core:domain` 的仓储接口上加方法；实现放 `infra:bili`。字段读取只写在 `mapper`，请求、重试、ack 只写在 API 分片。
5. 补 mapper 单测：拿一段**真实返回的 JSON 字符串**当固定样本。
6. 第三方（非 B 站）接口必须用不带 CookieJar 的客户端，参考 `SponsorSegmentClient`。

### 5.2 新增一个页面

1. 建 `feature:<名字>`，内部 `presentation/` + `application/`。
2. 路由写在 `core:navigation` 的契约里，`Activity`/导航壳只负责传参。
3. 页面入参**必须显式**，不许写进 `AppGraph.pendingXxx`（迁移期旧页面除外）。
4. 首屏状态要有三种：加载中 / 空 / 出错（现有页面的通病是只有"加载中"和"空白"）。

### 5.3 新增一个设置项

1. 在 `core:domain` 的 `SettingsRepository` 分组接口加字段，默认值只写一处；实现在 `feature/settings/application` 对应分组的 StateHolder。
2. 在 `app/src/main/assets/settings-index.json` 加描述，并在 `IndexedSettingBindings.kt` 的白名单接线；再运行 `python3 tools/sync-settings-catalog.py` 同步编排器。
3. 展示层通过 `SettingsBindings` 读写，不要自己新建 `SettingsStore`。
4. 涉及播放器/弹幕的，要在设置页和实际生效处都验证一遍。

### 5.4 改播放器行为

1. 决策逻辑写成 `core:domain` 的纯函数并补测试，照着 `VideoCollapsePolicy.kt`、`BackgroundPlaybackPolicy.kt` 写。
2. 播放器的三个敏感点：**旋转、画中画、后台播放**。改任意一个，另两个必须回归验证。
3. 具体约束见 §10.2。

### 5.5 改弹幕渲染

`danmaku-engine` 里已有清晰分层（`parser` / `engine` / `render` / `control`），**按它的接口扩展，不要在 `app` 里写渲染逻辑**。改动必须补测试——它是全项目测试最全的模块，别拉低水位。

---

## 6. 已知坑（真实踩过 / 代码里写死的约束）

| 坑 | 说明 |
|---|---|
| Miuix 版本锁 | composite build 不能混 AGP 版本，升级 Miuix 要同时对齐 AGP / Kotlin / Compose |
| 主界面限帧 | `MainActivity` 把窗口钉在 60Hz（底栏玻璃每帧要录整屏）。**删了会掉帧**，别当冗余代码清理 |
| `BUILD_STAMP` | 每次构建都变，导致 `versionName` 变化。是特性，不是 bug |
| debug 包名 | 自动加 `.debug` 后缀；`-Ppkg=` 会覆盖并**取消**该后缀 |
| `minSdk 33` | 不要加降级兼容代码；也不要用 34+ 才有的 API 而不做版本判断 |
| `FreezeWatchdog` | 只在 debug 启动（`AppGraph.init`）。别在 release 打开 |
| `LogCollector` | release 不初始化、不写文件；只有 debug 有崩溃记录 |
| `remember` 状态 | 屏幕旋转/进程回收会丢；需要保留的放 StateHolder，不要加全局单例补丁 |
| 页面传参 | 只走 `core:navigation` 的 `Route` 与 Intent 快照，禁止用全局变量隐式传参 |
| 同名 Kotlin 文件 | 两个模块里同 package、同文件名且含顶层函数，会生成同名 `FooKt`：能编译，装机后 `NoSuchMethodError` |
| R8 fullMode | `android.enableR8.fullMode=true`；反射/序列化相关改动要在 release 构建下验证 |
| Windows 跑 `checkLayering` | 需要设 `PYTHONUTF8=1`，否则按 GBK 读源码会失败 |
| Miuix 补丁 | `tools/miuix-patches/NavDisplay.kt` 由 `setup-miuix.py` 覆盖进快照；升级 Miuix 时必须重新生成 |

---

## 7. 测试与验证

```bash
gradlew.bat :danmaku-engine:test          # 快，先跑这个
gradlew.bat :app:testDebugUnitTest        # app 逻辑测试
gradlew.bat checkLayering                 # 依赖方向 + 尺寸审计，CI 必查
gradlew.bat :app:lintDebug                # CI 必查，发布构建不查
gradlew.bat :app:assembleDebug            # 最终必须过
```

**硬要求**：

- `core:domain` 及任何纯逻辑的新增/修改，**必须**有纯 JVM 测试（不启模拟器、不联网）。
- 覆盖不到的 UI 改动，在 PR 里贴**手动验证清单**。视频相关至少验证：进入播放 → 切清晰度 → 切分P → 全屏旋转 → 画中画 → 后台播放 → 退出 → 重新进入恢复进度。
- 不许为了让测试过而改测试的断言（除非原断言本身就是错的，且 PR 里说明）。

---

## 8. 文档索引

| 文件 | 内容 |
|---|---|
| `docs/AGENTS_HISTORY.md` | 2026-11 各次改动的原始检查点（归档，可能过时） |
| `docs/ARCHITECTURE_REVIEW.md` | 现状审查、新旧架构对比图、文件去向表、验收标准 |
| `docs/KOTLIN_SIZE_AUDIT.md` | Kotlin PSI完整尺寸基线、实际超标清单与严格任务 |
| `docs/MIGRATION_TODO.md` | 可领取的迁移任务清单（编号、前置、验收） |
| `docs/DEADLINER_GLASS_SYNC.md` | 玻璃材质与 Deadliner 的同步约定 |
| `docs/HYPERPILI_DYNAMIC_ALIGNMENT.md` | 动态页与上游实现的对齐说明 |
| `docs/HYPERPILI_MESSAGE_ALIGNMENT.md` | 消息页与上游实现的对齐说明 |
| `TeakUI/docs/PAGE_CHROME_SPEC.md` | 页面骨架规范 |
| `TeakUI/docs/PROVENANCE.md` | 组件来源与许可 |
| `README.md` | 面向用户的介绍与构建说明 |

---

## 9. 给 AI 助手的工作流程（建议照做）

1. **先读**：本文件 → `docs/ARCHITECTURE_REVIEW.md` 的"六个病灶" → 当前任务编号在 `docs/MIGRATION_TODO.md` 里的条目。
2. **再定位**：用搜索找真实调用点，不要凭文件名猜。
3. **小步改**：一次只做任务卡上写的事；扩大的部分记下来，另开任务。
4. **自检**：对着 §3 的依赖规则表和 §3 的完成标准（行数/参数）检查一遍。
5. **报告**：说明改了什么、为什么、怎么验证的、有什么没做。

---

## 10. 现行规则（按领域）

> 只写「不看代码容易踩坑」的约束。改了行为就直接改这里；来由查 `docs/AGENTS_HISTORY.md`。

### 10.1 状态、账号与协程

- 账号归属用 UID + revision（`SessionIdentity`），不能只比 UID：A→B→A 后旧结果也必须失效。首页/动态等资源经 `SessionResourceSlot` 持有。
- 请求前后都要核对页面、账号和代数；`close` 后拒收迟到结果，也不弹成功提示。替换控制器时先 `close` 再取消协程。
- 协程取消必须继续传播，不能当成失败；`busy` / `loading` 在 `finally` 释放，旧任务的 `finally` 不能清掉新任务的状态。
- 长期存在的 effect / 回调要读 StateFlow 当前值或 State 委托，不能捕获首次组合时的页码、速度、`playing` 等值。
- 分页失败保留已有内容和原游标；前台刷新失败不清空旧内容。
- 进程级实例由 `AppContainer` 持有，不要用 `object` / companion 另建可变单例。

### 10.2 播放器

- 前后台共用 `PlaybackController` / `PlaybackSessionStateHolder`，不要另建 ExoPlayer 或维护第二份进度。平台能力经 `VideoPlaybackPlatform` 访问，接口按播放器实例创建。
- 跨播放器暂停用 `PlaybackPauseRegistry`，要暂停全部已注册实例，不是只停最后一个。
- `background_play`（离开 App / 锁屏继续播）与 `show_disc_after_video`（退出视频页进画中画，键名沿用旧称）是两个独立设置。
- 亮屏且未锁屏时，App 完全不可见就暂停；只有锁屏允许看不见画面继续播。规则在 `BackgroundPlaybackPolicy.kt`。
- 保活按播放意图（`playWhenReady`）判断，不能用 `isPlaying`，否则缓冲时会被误停。
- 旋转策略按 `smallestScreenWidthDp` 的 600dp 判断设备，不能用旋转后的 `screenWidthDp`。
- `graphicsLayer` / draw 阶段读取的位置、进度要以 getter 传入，提前取值会让旋转后布局停在旧位置，或引起整层重组。
- 播放进度沿用 `playback_progress` 的键与 CSV 格式；磁盘缓存键见 `playbackCacheKeys`。
- 点播缓冲走 `VideoBufferProvider`，设计见 `docs/BUFFERING_DESIGN.md`；`DEFAULT_ADAPTIVE_BUFFERING` 默认关闭。
- 空降助手：`sponsor_skip_mode` 0 关闭 / 1 提示 / 2 自动。数据来自 BiliFlashDrop 社区节点，只发送 BV 号哈希前 4 位，请求不带也不接收 Cookie。
- 播放器角落：右上角是弱网提示，右下角是空降助手与缓存命中提示，紧贴底边的是在看人数（控件弹出时隐藏），新提示不要叠上去。

### 10.3 弹幕

- 过滤顺序固定：先过滤，再按原输入去重，最后按时间排序。
- 全屏输入点击发送时才读取发送器和文本；普通失败收起输入框但不清草稿。
- `DanmakuSettingsContent` 由设置、视频、直播共用，由 app 槽位装配，`feature:video` 不得依赖设置功能。

### 10.4 离线缓存

- 下载队列是进程级的 `DownloadQueueStateHolder`，按 bvid / cid / 清晰度标识；沿用旧 `video_cache` 目录、文件名和 JSON 字段。
- 删除或同 id 重下必须让旧任务失效，旧回调不得复活条目。

### 10.5 B 站接口的坑

- 直播首页 feed 必须带 `fnval=912&network=wifi&scale=2`；`card_data.small_card_v1` 是单个对象，不是列表。
- 直播拉流要带 `Referer: https://live.bilibili.com/`、web UA 和 Cookie，否则有地址也黑屏。
- 直播分区参数 `area_id` 与 `parent_area_id` 必须分开存。
- 热门列表的结束标记是 `data.no_more`，不是 `has_more`。
- 影视由 `season_type` 2/5/3/7 聚合，追剧列表用 `type=2`；页面复用 `BangumiPage`。
- 空间头图优先用 App 装扮图，网页版 `top_photo` 最后兜底。
- 消息收件箱走 gRPC 与复合 offsets，旧 HTTP 时间戳不能当新游标。协议字段由 `tools/generate-im-schema.py` 生成，见 `docs/HYPERPILI_MESSAGE_ALIGNMENT.md`。
- 私信图片先发，文字失败重试时不能重复发图片。
- 测试样本要注明来源和日期；自己构造的结构不能写成真实响应。

### 10.6 页面骨架与滚动

- 页面用 `TeakActivityScaffold` / `TeakPageScaffold`；大标题只要把 `TeakLargeTitle` 放在列表首项就自动生效，不要按页再包一层。
- 顶栏模糊要配合 `TrackTeakPageScroll`；不要自己画顶栏。规范见 `TeakUI/docs/PAGE_CHROME_SPEC.md`。
- 滚动容器铺满窗口，状态栏避让放进 `contentPadding`，不要在外面加 `statusBarsPadding`。
- 宽屏留白的滚动手势用 `TeakScrollContainer`，不要在列表祖先再叠 `scrollable`；限宽用 `centeredListWidth`。
- 下拉刷新共用 `PullRefreshSession` / `RefreshToTopEffect` / `HomePullRefreshBox`；骨架屏共用 `teakSkeleton`；视频列表行、卡片和宽度常量也已有共用实现，不要各页再写一份。
- `canScrollBackward` 传给下拉刷新时不能取反。
- 固定数量以外的长列表用懒加载，不要一次组合全部条目（合集、表情面板都踩过）。

### 10.7 玻璃材质与主题

- 在主壳 `layerBackdrop` 录制树**内**的组件（各主 tab 页面）不得读取该 Backdrop 画玻璃，否则 RenderThread 会递归崩溃；需要玻璃的顶栏放在录制树外（如 `MainMineChrome`）。
- 带 `graphicsLayer` 的节点阴影会被裁成方形，变换层要留出绘制余量。
- 界面风格 `interfaceStyle` 0 官方 / 1 经典 / 2 HyperOS 4，编号不能变；差异从 `TeakStyle` 的 design / layout 解析。改经典样式以 `TeakUiStyle.isClassic` 为门槛，不影响另外两种。
- HyperOS 中性色：`surface` 是页面层，`surfaceContainer` 是卡片层，不要反过来。
- 图标用 `AppGlyph`；Miuix 图标只用默认字重，Lucide 图标由 `tools/icons/generate_lucide.py` 生成，选择依据在 `docs/icon-presets/issue-16.json`。

### 10.8 首页、搜索与推荐

- 首页频道以 `HomeChannel` 的稳定 key 识别，pager 下标只表示显示顺序；推荐频道不可关闭（`HomeChannelPolicy`）。
- 顶栏搜索与 HyperOS 4 底部搜索共用 `SearchOverlay` 和 `SearchStateHolder`，不要复制业务或卡片。
- 推荐优化由 `RecommendationOptimizer` 管理，当前常开，只保留「清除记录」；游客不落盘，已显示的条目不重排，禁止伪造曝光或上报。

### 10.9 设置页

- 页面由 `settings-index.json` 渲染，它是唯一来源；`settings-seperation.json` 只描述一级分组。改文案、顺序时保留键、类型、默认值、`visible_when` 等字段。
- 设置页的返回转场由 `predictiveBackPreview` 控制是否跟手，两种情况共用同一套动画，不要另写一份。

### 10.10 图片与隐私

- 第三方站点不得接触登录 Cookie；`BiliCookieJar` 会按名字保存任何站点返回的 Cookie，所以外站请求不能用它。
- 表情图片用独立缓存按需加载，不预下载整包；头像、头图走 `ProfileImageCache`，先读缓存再请求。

### 10.11 更新与发布

- 应用内更新读取 GitHub Release；版本规则在 `core/domain/update`。发布只创建新标签，不覆盖已有标签。
- 推送 `main` 自动发正式版：从 `1.0.0` 起末位加一；想升中间位（如 `1.1.0`）就手动运行发布工作流并填版本号。
- 关于页显示的 commit 和编译时间由 Gradle 生成，不要手写。
