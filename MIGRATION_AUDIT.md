# MIGRATION_AUDIT.md

> 旧版 `D:\brawl-draft-app`（React 18 + TypeScript + Tailwind + Capacitor 6，`src/` 共 22,428 行）
> → 当前原生工程 `D:\ChesStars`（Kotlin + Jetpack Compose，`app/src/main/java` 共 3,977 行）。
>
> 本文只做盘点与对照，**不含任何业务代码改动**。第三栏的组件方案已按 `AGENTS.md` 约束（仅 `androidx.compose.material3` 官方组件 + `material-icons-extended` + MaterialKolor，禁 XML 布局、禁手搓控件）给出。

---

## 0. 结论摘要

原生版目前是「**算分内核已移植 + 最小可用壳**」：`DraftScoring` / `WinRateMatrix` / `MetaIndex` / `MetaParser` 与旧版逐项对齐，但**外围的 BP 交互、Ban 阶段、复盘引擎、数据同步、更新、备份、图标资源全部缺失**。

| 维度 | 旧版 | 原生版 | 覆盖率（粗估） |
| --- | --- | --- | --- |
| 代码量 | 22,428 行 | 3,977 行 | ≈ 18% |
| 一级页面 | 4 | 4 | 骨架齐、内容缺 |
| BP 二级流程 | 选图页 → BP 页（含 Ban/Pick 双阶段） | 单页（无 Ban、无选图页） | ≈ 25% |
| 算分引擎 | 1,512 行（Ban + Pick + 对位 + 阵容 + 顺位） | 426 行（仅 Pick） | ≈ 45% |
| 复盘引擎 | 990 行（9 档评级 + 画像权重） | 无（仅 7 档草稿评级） | 0% |
| 数据同步 | SWR + 4 段远程链路 + IndexedDB 缓存 | 仅 assets 静态 | 0% |
| 静态资源 | 108 头像 + 27 地图缩略图 + 6 模式图标 | 108 头像 | ≈ 75% |

**四个必须先决策的阻断项**（详见 §4）：Ban 阶段整体缺失、复盘引擎整体缺失、战绩数据模型字段不足（无比分/无战绩数值）、地图与模式图标资源缺失。

---

## 1. 旧版工程结构盘点

### 1.1 目录职责

| 路径 | 职责 | 关键文件 |
| --- | --- | --- |
| `src/App.tsx` | 唯一状态编排层：页面栈、返回键优先级、Tab 横滑、偏好、更新、弹层叠放 | 1,855 行 |
| `src/utils/draftEngine.ts` | BP 纯函数引擎（Ban/Pick/对位/阵容/顺位/槽位流转） | 1,512 行 |
| `src/services/reviewEngine.ts` | 局后技术复盘（场均归一化 → 画像加权 → 9 档评级） | 990 行 |
| `src/services/matchHistoryStore.ts` | 战绩存储（归一化、自洽校验、上限 200、React 绑定） | 711 行 |
| `src/services/metaStore.ts` / `metaRemote.ts` / `metaCache.ts` | 数据仓库：缓存优先 + 静默远端 + 手动拉取；4 段降级链路；IndexedDB 持久化 | 402 / 355 / 160 行 |
| `src/services/themeStore.ts` | 四档外观 + Monet 微染 + 自定义强调色（写 `data-*` 属性） | 484 行 |
| `src/services/updateChecker.ts` | 双通道版本检测（version.json 三段链路 → GitHub Releases 兜底） | 299 行 |
| `src/services/backupStore.ts` | 备份导出/导入（schema 校验 → 覆盖式落盘） | 193 行 |
| `src/services/reviewSfx.ts` / `customSfxStore.ts` | 复盘音效：按评级分发、静音开关、自定义音频 Blob 存 IndexedDB | 21,774 B / 9,429 B |
| `src/components/*.tsx` | 20 个视图组件（DraftBar / TopBar / MapPicker / MatchReviewSheet / MatchSaveSheet / SettingsView / AboutView 等） | 约 6,500 行 |
| `src/utils/*.ts` | 手势、返回栈、池分区、展示映射、长按、视口 | `useSwipeBack` 412 行、`swipeNav` 94 行、`pool` 79 行、`display` 219 行 |
| `public/` | 静态资源：`brawlers/` 108、`maps/` 27、`modes/` 6、`icons/` 4 | — |
| `scripts/` | 资源生成与校验：`gen-rarity.mjs`、`fetch-map-thumbs.mjs`、`fetch-avatars.mjs`、`verify-*` | — |

### 1.2 页面流转全链路

```
应用启动
└─ 首屏加载（metaStore.init：IndexedDB 缓存 → 内置 JSON → 后台静默远端）
   ├─ 失败 → 错误页（分类原因：超时/断网/状态码/文件损坏 + 重试）
   └─ 成功 → 主壳（底部 4 Tab）

主壳（Scaffold 等价物：内容区 + BottomNav，底栏可隐藏）
├─ Tab「BP 助手」(draft)
│  ├─ screen = 'select'  → MapPicker（全页，非浮层）
│  │   一级：按模式分组行（模式图标 + 模式名 + 地图数 + 展开箭头）
│  │   二级：手风琴展开的地图网格（缩略图 + 译名 + 英文名 + 样本量）
│  │   ※ 首次启动无返回按钮；从 BP 顶栏进来才有（X）
│  └─ screen = 'draft'   → BP 面板（280ms 进场 / 180ms 退场）
│      ├─ firstPick === null → 前置态：底部「蓝先 / 红先」两个大按钮，禁止任何录入
│      └─ firstPick !== null → 正式 BP
│          ├─ Ban 阶段：6 个 Ban 槽（0-2 蓝 / 3-5 红）+ 空 Ban 入口
│          └─ Pick 阶段：蛇形 1-2-2-1，双方各 3 槽
│              ├─ 点英雄格 → 落子；长按 → MatchupSheet（本图对位）
│              ├─ 长按/点已选槽 → 清空；长按已选 → MatchupSheet
│              ├─ 点空槽 → 切换激活槽（决定推荐视角与标题）
│              └─ 6 手选完 → 「保存到历史对局」CTA（指纹去重）
├─ Tab「战绩」(history)
│  └─ 概览条（已记录 / 胜率 / 待补录）+ 对局卡片列表
│     └─ 卡片三按钮：复盘 → MatchReviewSheet ／ 编辑 → MatchSaveSheet ／ 删除（二次确认）
│        └─ MatchReviewSheet「编辑战绩」→ 关复盘 → 开 MatchSaveSheet → 存完回复盘重算
├─ Tab「设置」(settings)  ← settingsStack 多级栈
│  ├─ 主界面：外观 / 偏好 / 通用 三组
│  ├─ depth 0「主题与外观」→ 外观模式 4 档 + 微染开关 + 强调色 + 自定义调色盘
│  ├─ depth 0「BP 与复盘设置」
│  │   ├─ 批量屏蔽（depth 1）
│  │   └─ 自定义音效（depth 1）
│  └─ depth 0「数据与缓存」→ 数据源/日期/总量/门槛 + 立即拉取 + 检查更新
└─ Tab「关于」(about)  ← aboutPage 单层子页
   ├─ 开发者 / 社区（Discord / QQ / GitHub）
   ├─ 应用与数据：备份导出 / 备份导入
   └─ 项目：更新日志 / 引用 / 隐私政策
```

### 1.3 返回键优先级（`utils/backNavigation.ts` 的 `decideBack`）

旧版把返回键收敛成**单次决策、单步执行**，顺序固定：

1. 关闭最上层模态：`review` → `matchSheet` → `matchup` → `detail` → `update` → `themeColor` → `languageMenu`
2. 关闭设置/关于子页（按当前 Tab 分派）
3. 运行栈顶 `backGuard`（保存抽屉的脏检查）
4. 非 draft Tab → 回 draft
5. `screen === 'draft'` → `leaveDraft()`（播退场再回选图）
6. 已在首屏 → 2 秒内二次返回才退出，否则弹 Toast「再滑一次退出应用」

### 1.4 数据流向

```
                  ┌─────────────── IndexedDB（metaCache，整份 JSON） ───────────────┐
                  │ 读：init 优先命中 → source='cache'                              │
                  │ 写：静默更新 / 手动拉取成功后落盘（失败仅本次会话有效）          │
                  └────────────────────────────────────────────────────────────────┘
                                        ▲
assets/data/brawl_meta.json ──内置兜底──→ metaStore.init() ──→ MetaSnapshot
（20s 超时、0 重试）                     │  meta / index / source / updatedAt
                                        │  dataDate / totalBattles
                                        ▼
              metaRemote.fetchRepoJson（新鲜优先 4 段）
              ① GitHub Commit API 取 sha（4s）→ jsDelivr@<sha>
              ② GitHub Raw（15s）
              ③ ghfast.top 反代 Raw
              ④ jsDelivr@main（可能 12h 旧副本，靠响应头 Age 识别）
                                        │
                                        ▼
                          shouldReplaceMeta()（schema_version → updated_at → hasCache）
                                        │
                     ┌──────────────────┴──────────────────┐
                     ▼                                     ▼
          静默更新（silentCheck）                 手动 pullNow（返回结构化 PullResult）
          失败一律忽略                            latest / updated / stale / failed(timeout|offline|blocked|unavailable)

本地偏好：localStorage（主题 4 键、语言、屏蔽名单、音量、揭晓间隔、数值精度、已忽略版本）
战绩：localStorage 单键 JSON 信封（schemaVersion + records[]，上限 200，读写成对归一化）
备份：上述战绩 + 5 项偏好 → 单个 .json（schema 校验通过才覆盖落盘）
```

---

## 2. 逐模块三栏对照

### 2.1 应用外壳与导航

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案（官方 M3） |
| --- | --- | --- |
| 4 个一级 Tab：`draft → history → settings → about`，`MAIN_TABS` 为唯一顺序来源（`BottomNav.tsx`） | ✅ `TopLevelDestination` 枚举已对齐，`NavigationBar` + `NavHost` 已接 | 保持 `NavigationBar` + `NavigationBarItem`；`selectedIcon/unselectedIcon` 双态已就位 |
| 底栏 68dp + 安全区；选中态为 64×32 药丸 + `secondary-container`；切换 220ms `scaleX(.45→1)` | ⚠️ 用默认 `NavigationBar`（M3 自带药丸指示器），无自定义 220ms 弹性 | `NavigationBar` 默认 indicator 即官方药丸，**不手搓**；动效交给 `NavigationBarItemDefaults` 默认 |
| 一级页面左右横滑切页：1:1 跟手、8px 轴向锁、屏宽 25% 或轻扫（≥24px 且 ≥0.35px/ms）提交、首尾 0.32 阻尼最多露 56px、190ms 切页 | ❌ 完全缺失（只能点底栏） | `HorizontalPager`（`androidx.compose.foundation.pager`，官方组件）+ `PagerState`；阻尼由 `userScrollEnabled` + 首尾页 `pageCount` 天然实现；`animateScrollToPage` 曲线用 `tween(190, easing = ...)` |
| 五条横滑禁用：BP 操作态、弹层打开、二级子页打开、屏幕左右 28px 边缘、横滑子容器/输入焦点内 | ❌ 缺失（无手势） | `userScrollEnabled = !overlayOpen && !draftLocked && stack.isEmpty()`；边缘 28dp 由 `PagerState` 的 `NestedScrollConnection` 或干脆不做（Android 已有系统返回手势，见下条） |
| 预测性返回：前景 `translate3d` + `scale 1→0.90` + 圆角 `0→28px` + 投影浮起 + 底层遮罩 `opacity 1→0` / `blur 12px→0`，260ms | ⚠️ 仅有 `NavHost` 默认 `slideInHorizontally(it/8) + fadeIn()`，无跟手、无缩放圆角 | 二级页改用 `AnimatedContent` + `PredictiveBackHandler`（`androidx.activity.compose`）；视觉用 `graphicsLayer { scaleX/scaleY, shape = RoundedCornerShape(28.dp) }` 随 progress 映射 |
| 底部导航在 BP 矮视口 / 横屏时隐藏，让位给英雄池 | ❌ 未实现（底栏只在非一级路由隐藏） | 复用现有 `AnimatedVisibility` 包裹，条件加 `!isDraftBoardCompact` |
| 二级子页整屏覆盖 + 底层左移 22px + 逐层 zIndex；退场时先收回底层偏移 | ⚠️ 只有一层 `settings/theme` 路由，无栈、无底层让位 | `NavHost` 多级 route + `AnimatedContent` 的 `slideInHorizontally`；底层让位用 `Modifier.offset { IntOffset(-22.dp.roundToPx(), 0) }` |
| 全局 Toast（2s 自动消失、抽屉打开时改到顶部、`aria-live`） | ❌ 缺失 | `Snackbar` + `SnackbarHostState`（`Scaffold.snackbarHost`），`SnackbarDuration.Short` |

### 2.2 地图选择

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| **独立全页** `MapPicker`（不是浮层）：大标题「选择地图」+ 可滚动内容区 + 顶部渐隐 | ❌ 无选图页；地图靠 `ModalBottomSheet` 里一个纯文字列表 | 新增 `MapPickerScreen`（独立 route `draft/maps`）：`Scaffold` + `LargeTopAppBar`（`TopAppBarDefaults.exitUntilCollapsedScrollBehavior`）+ `LazyColumn` |
| 一级按模式分组行：模式图标 32dp + 模式名（模式主题色）+ 地图数药丸 + 展开箭头；整行带 8% 模式色蒙版 | ❌ 缺失（只有一排 `FilterChip` 模式筛选） | `ListItem` + `leadingContent = Image(assets/modes/{mode}.png)` + `trailingContent = Icon(KeyboardArrowDown)`；展开用 `AnimatedVisibility(expandVertically())`；模式色蒙版用 `Modifier.background(color.copy(alpha = .08f))` |
| 二级地图网格：2 列（横屏 3~4 列）；缩略图 `contain` 完整显示 + 译名 + 英文名 + 样本量；当前地图高亮 + ✓ | ❌ 缺失（无缩略图，无样本量） | `LazyVerticalGrid(GridCells.Fixed(2))`；卡片 `Card(onClick=…)` + `Image(painterResource/asset, contentScale = ContentScale.Fit)` + `Column{Text(译名); Row{Text(英文名); Text("${n} 场")}}` |
| 缩略图缺失兜底：模式色斜向渐变 + 6px 网格纹理 + 地图图标（`MapThumb.tsx`） | ❌ 缺失（连资源都没有） | `Box` + `Brush.linearGradient` + 自定义 `drawBehind` 网格；图标用 `Icons.Rounded.Map`。**需先补 27 张缩略图资源**（见 §5） |
| 默认全部收起（多开手风琴，非互斥） | ❌ 无 | `mutableStateMapOf<String, Boolean>`，点击 toggle |
| 从 BP 顶栏进入时右上角 X；首次启动无返回键 | ❌ 无 | `TopAppBar.navigationIcon` 按 `canGoBack` 条件渲染 `Icons.Rounded.Close` |

### 2.3 BP 面板：Ban 阶段（**最大缺口**）

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| Ban 槽 **固定 6 格**，位置即归属：0-2 蓝队 / 3-5 红队（`BAN_SLOTS=6`、`BAN_SLOTS_PER_TEAM=3`） | ❌ **完全没有 Ban**：`DraftSession` 只有 `allyPicks/enemyPicks`，无 `bans` | `DraftSession.bans: SnapshotStateList<Int?>` 定长 6；`data class BanSlot(index)` |
| `EMPTY_BAN = -1` 哨兵：占满槽位但不锁英雄（盲 Ban 撞车 / 对面没 Ban 到人） | ❌ 缺失 | 常量 `EMPTY_BAN = -1`；槽值类型 `Int?`，`-1` 表示空 Ban |
| 空 Ban 入口：Ban 阶段常驻在选人面板最前面，一行「空 Ban / 本槽位不 Ban 英雄 · 可重复使用 / 跳过」 | ❌ 缺失 | `ListItem` + `leadingContent = Icon(Icons.Rounded.Block)` + `headlineContent` + `trailingContent = Text("跳过")` |
| Ban 池剔除口径：剔除已被 Pick 的、**同队**已 Ban 的；**保留对方已 Ban 的**（盲 Ban 重复是常态） | ❌ 缺失 | `banCandidates()`：`!isPicked && !isBannedBySide(banSide)` |
| Ban 槽空槽显示全局序号（1-6），空格序号按归属方着色（蓝 45% / 红 45%） | ❌ 缺失 | `Text("${index+1}", color = teamColor.copy(alpha = .45f))` |
| 有英雄时：灰度头像 + 红色 X 叉（`opacity-60 grayscale`） | ❌ 缺失 | `Image(colorFilter = ColorFilter.colorMatrix(grayScale))` + `Canvas` 画两条 1.5dp 斜线 |
| 空 Ban 显示中性 `Ø` | ❌ 缺失 | `Text("Ø", fontWeight = Bold)` |
| 激活 Ban 槽：`border-body` + `ring-2 ring-fg/80` + 呼吸光晕 `ban-active-glow` | ❌ 缺失 | `Card(border = BorderStroke(2.dp, colorScheme.onSurface))` + `Modifier.drawBehind` 光晕或 `animateFloatAsState` 呼吸 alpha |
| Ban 行右端「蓝先 / 红先」紧凑切换按钮（42×30 / 52×36，纯文字无图标） | ⚠️ 只有顶部 `SegmentedButton` 切先手，位置在配置条 | 保留 `SegmentedButton`（官方组件，符合规范），Ban 行右端可加 `AssistChip` 做快捷切换 |
| Ban 分算法：出场率 50% + 地图强度 35% + 先手优先级 15%（`banScoreOf`） | ❌ 未移植 | 在 `DraftScoring` 补 `banScoreOf()` / `banRecommendations()`，权重常量同名 |
| Ban 理由文案（8 条：强度顶端/较高、出场率极高/偏高、适合先手、平滑胜率、威胁度极高、无样本） | ❌ 未移植（无 reasons 体系） | 数据类 `ScoreReason(tone, textRes, delta)`；文案进 `strings.xml` 三语 |

### 2.4 BP 面板：槽位与顺位

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 先手前置态：`firstPick === null` 时底部换成两个大按钮（蓝先/红先，26px 粗体，104dp 高），**禁止任何录入** | ❌ 缺失：`firstPick` 默认 `ALLY`，一进页就能选 | `DraftSide?` 可空；`firstPick == null` 时 `Column` 内渲染两个 `FilledTonalButton`（`height(104.dp)`，`shape = RoundedCornerShape(12.dp)`，蓝/红 `containerColor`） |
| 蛇形顺位 1-2-2-1：先手方拿 1/4/5，后手方拿 2/3/6，`firstPick=enemy` 整条镜像 | ✅ `DraftSession.sequence()` 已实现且正确 | 保持；`slotPickNumbers()` 输出给槽位角标 |
| 槽位显示**全局第几手**角标（已选/空槽都标；已选时贴左上/右上黑底白字 8px） | ❌ 缺失（只显示队内 1/2/3） | `Box` + `Surface(shape = RoundedCornerShape(2.dp), color = Color.Black.copy(alpha = .7f))` 内 `Text("$pickNo")` |
| 槽位信息区：已选显示**本图基础分**（`slotBase`，不带动态修正）+ 顺位 chip（先手/后手） | ⚠️ 显示的是**落子当时的动态分** + 7 档符号，语义不同 | `slotBase()` 移植：只取 `stat.score` + `pickOrder`；分数按 `baseScoreColor` 分档着色 |
| 中轴竖排 **3 格对位色条**：绿/红/黄/深灰，对应对方第 1/2/3 槽；`matchupCell()` 对称取数 | ❌ **完全缺失**（这是旧版最核心的视觉信息） | `Column` 内 3 个 `Box(Modifier.weight(1f).background(color, RoundedCornerShape(1.dp)))`；`width(5.dp)`；颜色由 `CounterLight` → `colorScheme` 映射（见 §3.3） |
| 清空槽位：Ban 位只置 `null`（后续不前移，避免串队）；Pick 位移除该位 | ⚠️ 有 `clear(slot)`，但 Pick 位用置 null（不前移），与旧版「移除」语义不同 | 保持置 null 更安全，但需保证 `takenIds()` 与顺位计算按「非空计数」而非索引 |
| 智能跳转 `nextSlot()`：Ban 未满→继续 Ban；否则按序列找下一空位；序列走完→补任意空槽；再→补 Ban | ⚠️ `nextEmptySlot()` 只按序列找，无 Ban 分支、无兜底补位 | 完整移植 `nextSlot()` 四段逻辑 |
| 撤回栈（最多 30 步），切先手/换图/重置清空；「只切换激活槽位不入栈」 | ❌ 无撤回 | `ArrayDeque<DraftSnapshot>`（`rememberSaveable` + 自定义 `Saver`）；`applyState()` 统一入栈 |
| 重置整局：清 6 Ban + 双方选人，回 Ban 第 1 位，**保留地图与先手方** | ⚠️ 有 `reset()`，但换 `sessionId`（旧版重置不换 id） | `reset()` 保留 `sessionId`；换图/换先手才换 id |
| 换图 = 开新局（清历史、先手回未选择）；选了同一张图只回 BP 不打断进度 | ❌ 缺失（换图直接 `reset()`） | `selectMap()` 内判 `draft?.mapName == map` 短路 |
| 竖屏矮视口进 BP 自动平滑跳过地图卡（双 rAF + `scrollTo`） | ❌ 缺失 | `LazyListState.animateScrollToItem(1)` 于 `firstPick` 首次赋值后 `LaunchedEffect` 触发 |

### 2.5 英雄池与推荐列表

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| **第一区「高优先推荐」**：推荐分前 12 名（`TOP_PICK_COUNT=12`），独立 18px 圆角卡片，标题随视角变（我方=「高优先推荐」蓝 + Flame 图标；敌方=「敌方可能会选」红 + Swords 图标），右上角显示数量 | ❌ 完全缺失（只有一条平铺列表） | `Card(shape = RoundedCornerShape(18.dp))` + 标题 `Row{Icon; Text; Text(count)}`；`LazyVerticalGrid(GridCells.Fixed(4))` 内嵌（用 `FlowRow` 避免嵌套滚动） |
| **第二区全英雄池按稀有度分栏**：初始/稀有合并、超稀有、史诗、神话、传奇、超凡；每栏标题色点 + 名称 + 数量；栏卡片带 14% 底色 + 30% 描边 | ❌ 完全缺失 | `Card` + `border = BorderStroke(1.dp, rarityColor.copy(alpha = .3f))` + `containerColor = rarityColor.copy(alpha = .14f)`；标题 `Row{Dot; Text}` |
| 分区**不剔除** Top12 已上榜英雄（上下重复是预期） | — | 保持 |
| 英雄格：左侧 3 格灯条 + 头像（86% 宽）+ 左上推荐名次角标 + 右上「已屏蔽」角标 + 右下「已 Ban」角标 + 名称 + 本图基础分 + 顺位 chip | ⚠️ 只有 `ListItem`：圆形头像 + 名称 + 对位均值 + 分数 + 7 档符号 | 自定义 `BrawlerTile`（非 ListItem，因为信息密度不同）：`Column` 内 `Row{灯条; Box{Image; 角标}}` + `Text(名称)` + `Row{Text(分数); PickBadge}`；**格子本体用 `Box + clickable`，不伪造 ListItem** |
| 职业筛选：8 个胶囊（全部 + 7 职业），横向滚动不换行，选中态用职业色 18% 底 + 60% 描边 | ✅ 有 `FilterChip` + `LazyRow`，但职业色未用（全走主题色） | `FilterChip(colors = FilterChipDefaults.filterChipColors(selectedContainerColor = classColor.copy(alpha = .18f)))`；`border` 用 `FilterChipDefaults.filterChipBorder` |
| 职业筛选在**建池之前**过滤（所以 Top12 是该职业内前 12，不是全局前 12 再筛） | ⚠️ 先 `rankPicks` 再 `filter`，等价于旧版；但无 Top12 分区 | 保持顺序：`candidates → classFilter → buildPool` |
| 屏蔽名单：只过滤「己方选人阶段」的 Top12（Ban 推荐与敌方预判不过滤）；池内只降透明 + 角标，**不拦点击** | ❌ 完全缺失 | `DataStore` 存 `Set<Int>`；`alpha(if (blocked) .4f else 1f)` + 角标 `Icon(Icons.Rounded.VisibilityOff)` |
| 列表**无搜索框**（旧版只有职业筛选） | ✅ 原生**新增**了 `OutlinedTextField` 搜索 | 保留（增量功能），但建议挪到筛选行右侧做成可展开的 `SearchBar`，避免占一整行 |
| `hasData=false` 的英雄：分数按中性 50 占位、**仍可被选中**、卡片降透明、分数显示 `—`、排在列表最后 | ❌ **行为不一致**：`rankPicks()` 只遍历 `mapStatTable[mapName]`，该图无数据的英雄**直接不出现** | 改为遍历 `index.brawlers`（全量 108），缺数据时 `statFor()` 返回中性占位并标 `hasData=false`；排序 `hasData` 优先 |
| 排序：`hasData` 优先，再按分数降序 | ⚠️ 只按分数降序 | 加 `sortedWith(compareByDescending<PickEvaluation>{it.hasData}.thenByDescending{it.score})` |

### 2.6 算分引擎对齐核验

| 参数 / 规则 | 旧版 `draftEngine.ts` | 原生 `DraftScoring.kt` | 状态 |
| --- | --- | --- | --- |
| `W_BAN_USE / W_BAN_SCORE / W_BAN_FIRST` | 0.5 / 0.35 / 0.15 | — | ❌ 未移植 |
| `W_PICK_COUNTER / WR / SCORE / COMP` | 0.4 / 0.25 / 0.25 / 0.1 | 0.4 / 0.25 / 0.25 / 0.1 | ✅ |
| `W_ENEMY_SCORE / W_ENEMY_USE` | 0.7 / 0.3 | — | ❌ 未移植（敌方视角被并入 `evaluatePick`，语义不同） |
| `COUNTER_FULL_SCALE` | 15 pp | 15.0 | ✅ |
| `WR_MIN_SAMPLE / WR_FULL_SAMPLE` | 15 / 80 | 15.0 / 80.0 | ✅ |
| `TAG_THRESHOLD`（判双绿/三绿） | 5 pp | 5.0 | ✅ |
| `TAG_LABEL_PP`（卡片标签） | 4 pp | — | ❌ 未移植（无标签体系） |
| `MATCHUP_LIGHT_PP`（色条三态） | 1.5 pp | 1.5 | ✅ |
| `COUNTER_POSITION_MULT` | 1 / 1.2 / 1.55 | 1.0 / 1.2 / 1.55 | ✅ |
| `COUNTER_SYNERGY` | 2→1.15, 3→1.35 | 同 | ✅ |
| 阵容结构 5 条（+30 / +22 / +25 / −14 / +16） | ✅ | ✅ 逐条一致 | ✅ |
| `orderAdjust` | +7 / −5 / +6 / −2 | 同 | ✅（但无理由文案） |
| Log5 / `predictedWinRate` / `toProbability` | ✅ | ✅ 逐行一致 | ✅ |
| 中性占位 `NEUTRAL_STAT` | ✅ 全量遍历兜底 | ⚠️ 函数存在但 `rankPicks` 未用 | ⚠️ |
| `hasData` 排序优先 | ✅ | ❌ | ❌ |
| `evaluateBrawler`（任意英雄拆解，含已选/已禁） | ✅ | ❌ | ❌ |
| `slotBase`（槽位只展示静态基础分） | ✅ | ❌ | ❌ |
| `brawlerMatchups`（长按对位榜：地图→模式兜底、双向边合并取负） | ✅ | ❌ | ❌ |
| `matchupCell`（3×3 格对称取数） | ✅ | ✅ `WinRateMatrix.lookup` 已对称 | ✅（但无 UI 消费） |
| `buildCounterTags` / `enemyThreatTags` | ✅ | ❌ | ❌ |
| `ScoreBreakdown`（base/counter/wr/comp 权重与贡献） | ✅ | ⚠️ `PickEvaluation` 有分项值，但无权重/贡献/理由 | ⚠️ |

### 2.7 对位弹窗与算分明细（长按链路）

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 英雄格**长按**（`useLongPress`：移动 <10px 且 >350ms 触发；`contextmenu` 右键兜底；触发后抑制 click） | ❌ 无长按（`ListItem` 只有 click） | `Modifier.pointerInput { detectTapGestures(onLongPress = …, onTap = …) }`；触感用 `LocalHapticFeedback.performHapticFeedback(LongPress)` |
| `MatchupSheet`：底部抽屉；头部头像 44 + 译名 + 顺位 chip + 地图·模式 + 本图评分；Tab 切换「劣势 N / 优势 N」；列表每行：头像 + 译名 + 顺位 + 本图分 + 样本 + delta（红/绿）；底部「查看算分明细」+ 模式级兜底提示 | ❌ 完全缺失 | `ModalBottomSheet`（官方）+ `sheetState = rememberModalBottomSheetState()`；Tab 用 `SecondaryTabRow` 或 `SingleChoiceSegmentedButtonRow`；列表 `LazyColumn` + `ListItem` |
| 对位数据来源：地图层 Top-K 边 → 模式层兜底；`collectEdges` 同时收「自己名下」与「别人指向自己（取负）」的边，避免漏掉近 1/3 对手 | ❌ 未移植 | 移植 `collectEdges()`：先遍历 `mapEntry.brawlers` 中 self 的 `matchups`，再扫其余英雄是否有指向 self 的边并取负 |
| 排序：劣势按 delta 升序（最怕的在前），优势按 delta 降序；`minSamples` 默认 0（后端已过滤） | ❌ | 保持 |
| `BrawlerDetail` 算分明细：4~5 条权重条（label + ×权重% + 分值 + →贡献），条形宽度 = 分值、颜色 4 档（≥75 绿 / ≥55 天蓝 / ≥45 灰 / 其余红）；顺位修正单独一行；「加减分明细」逐条圆点 + 文案 + delta；「对我方/敌方已选英雄」逐行对位（含预期胜率、样本、delta） | ❌ 完全缺失（无法解释任何一分） | `ModalBottomSheet` + `LinearProgressIndicator(progress = {value/100f}, color = barColor)`（官方组件，替代自绘条）+ `ListItem` 逐行理由；delta 用 `Text(color = if (d>0) 绿 else 红)` |
| 明细页内「不喜欢 · 屏蔽推荐」按钮（琥珀描边 → 已屏蔽收敛为中性灰） | ❌ 缺失 | `FilledTonalButton` / `OutlinedButton` 双态；颜色走 `colorScheme.tertiary` 而非硬编码琥珀 |

### 2.8 战绩列表

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 概览条三格：**已记录 / 胜率 / 待补录**（待补录 >0 时金色）；胜率分母**严格排除 pending** | ⚠️ 三格是「总数 / 胜率 / 平均分」，**无待补录** | 改为 `已记录 / 胜率 / 待补录`；`Row` 三个 `Column(weight(1f))` |
| 待补录提示行：「N 场待补录，点卡片补上比分」 | ❌ 缺失 | `Text(color = colorScheme.tertiary)` 条件渲染 |
| 对局卡片：模式图标 + 地图译名 + 时间（MM-DD HH:mm）+ 结果胶囊（胜/负/待补录 + 比分）+ 模式名 + 我方 3 头像 vs 敌方 3 头像 + 「我/最佳」摘要行（K/D/DMG） | ⚠️ 只有地图 + 时间 + 7 档符号 + 分数 + 双排头像 + 结果 `SegmentedButton`；**无比分、无「我/最佳」摘要、无模式图标** | `Card` 内 `Row{Image(modeIcon); Text(map); Text(time)}` + `Row{结果胶囊}` + `Row{3 头像; Text("VS"); 3 头像}` + 可选摘要行 |
| 卡片三按钮：**复盘**（主色）/ 编辑（或「补录战绩」）/ 删除 | ⚠️ 只有删除 IconButton + 结果分段按钮 | `Row` 三个按钮：`FilledTonalButton`（复盘）+ `OutlinedButton`（编辑）+ `OutlinedButton`（删除）；**删除不用 IconButton**，避免误触 |
| 删除**二次确认**（内联红色确认条，不弹窗） | ❌ 直接删除，无确认 | 卡片内 `AnimatedVisibility` 切换成红色确认行（`Surface(color = errorContainer)` + 两个 `TextButton`），或统一用 `AlertDialog` |
| 「待补录」点复盘 → 不开复盘，改开编辑抽屉 + Toast「先选择胜负比分再复盘」 | ❌ 缺失（无复盘、无提示） | `if (result == Pending) { openEdit(); snackbar() }` |
| 空态：图标 + 「还没有记录对局」 | ✅ `EmptyState` 已有 | 保持 |
| 清空全部：顶栏图标 + 确认弹窗 | ✅ `AlertDialog` 已有 | 保持 |

### 2.9 保存 / 编辑战绩抽屉（**字段级缺口**）

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 比分 4 枚胶囊：胜 2:0 / 胜 2:1 / 负 1:2 / 负 0:2；**再点一次取消**回待补录 | ❌ 缺失：`MatchRecord` 只有 `result: Win/Loss/Pending`，**无比分** | `data class MatchScore(ally: Int, enemy: Int)` + 枚举 4 档；`SingleChoiceSegmentedButtonRow` 不行（需可取消），用 4 个 `FilterChip`（`selected` 可反选） |
| 快捷路径「先存阵容，打完再补录」→ 直接 pending 落库 | ❌ 缺失 | `Card(onClick)` + `Icon(Icons.Rounded.Save)` + 标题 + 一行副标题（此处副标题**必要**，说明会丢什么） |
| 双方战绩 Tab 切换（我方/敌方），每队 3 行 | ❌ 缺失 | `PrimaryTabRow` 或 `SingleChoiceSegmentedButtonRow` |
| 每行 5~6 个数字框：击杀 / 死亡 / 造成伤害 / 治疗 / 承伤 / 模式专属（淘汰赛无第 6 项） | ❌ 缺失 | `Row` 内 3 个 `OutlinedTextField(keyboardOptions = KeyboardOptions(keyboardType = Number))`，`label = { Text("击杀") }`，`singleLine = true` |
| 模式专属指标按模式变：足球=进球、热区=秒、赏金=星星、金库=伤害、宝石=颗 | ❌ 缺失 | `objectiveKindOf(mode)` → 5 种 `ObjectiveKind`，label 走 `strings.xml` |
| 「万」单位录入（`8.02` ↔ `80200`）+ 「准确」整数模式，一键切换；落库永远是原始整数 | ❌ 缺失 | `Text("万")` 作为 `suffix`（`OutlinedTextField(suffix = { Text("万") })`）；切换只重排显示文本，不动原始值 |
| 空串 = 未填（null），**绝不补 0**（0 杀 ≠ 没填） | ❌ 缺失 | 解析函数返回 `Int?`；`TextField` 值为 `String`，空串→null |
| 「我」标记（仅我方，全局唯一）+ 「最佳」标记（跨双方唯一，勾一个清其余 5 个） | ❌ 缺失 | `FilterChip(selected = isSelf)`；「最佳」用 `Icon(Icons.Rounded.EmojiEvents)` 的 `IconToggleButton` |
| 全场单项最高**金标**（6 人一起比，>0 且并列都算；死亡不算领跑项） | ❌ 缺失 | 预计算 `leaderKeys: Set<String>`；`OutlinedTextField(colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = 金))` + `label` 金色 |
| 脏检查：新建局完全没填 → 关闭不落库（不写空白条目）；编辑局一律视为有内容 | ❌ 缺失（无抽屉） | `isDirty()` 纯函数 + `BackHandler` 复用同一入口 |
| 所有关闭手势（×/遮罩/Esc/返回键）走同一路径：先落库再关 | ❌ 缺失 | `onDismissRequest` + `BackHandler` 都调 `requestClose()` |

### 2.10 复盘引擎与复盘浮层（**整块缺失**）

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 场均归一化：2:0/0:2 按 2 局、2:1/1:2 按 3 局；只对已录入项计分 | ❌ 无复盘引擎 | 新建 `data/review/ReviewEngine.kt`，纯函数，逐行移植 `reviewEngine.ts` |
| 英雄画像 6 类（healer / utility_support / frontline_tank / assassin / marksman_artillery / damage_controller），按英文名覆盖表 + 官方职业兜底 | ❌ 缺失 | `enum BrawlerArchetype` + `ARCHETYPE_BY_NAME: Map<String, Archetype>`（key = 归一化英文名） |
| 模式权重表 6 套（knockout/bounty/brawlBall/hotZone/heist/gemGrab），未登记模式按 gemGrab | ❌ 缺失 | `data class WeightSet(kd, kill, survival, damage, healing, tanking, objective)` + `Map<String, WeightSet>` |
| 画像权重系数（奶妈治疗 ×3.2、坦克承伤 ×1.9、刺客击杀 ×1.55…）+ 金库刺客特例 | ❌ 缺失 | 同上，`Map<Archetype, PartialWeightSet>` |
| 死亡惩罚 13 / 18（赏金·淘汰赛）；金库拆箱流惩罚 ×0.6 + 保底 58 分 | ❌ 缺失 | 常量 + `heistCarry` 判定 |
| 承伤只对前排开放（坦克 1 万 / 刺客 1.3 万门槛），场均死亡 ≥3.5 直接剔除 | ❌ 缺失 | `TANKING_TARGET_BY_ARCHETYPE` + `TANKING_DEATH_GATE` |
| 治疗：奶妈始终计分；非奶妈场均 <22000 不计、且只给 0.6 权重（扣脱战回血） | ❌ 缺失 | 同上 |
| 队内占比（伤害/击杀）三人数据齐全才启用，`SHARE_BLEND = 0.28` | ❌ 缺失 | 需 `sharesAvailable` 前置判定 |
| 比分基线 +6/+3/0/−6；👑 最佳 +8；领跑项每项 +2（上限 +5，承伤只做金标不加分） | ❌ 缺失 | 常量 |
| **9 档评级**（!! / ! / ★ / ✓ / 📖 / ?! / ? / × / ??），带情境规则：`!!` 需 ≥92 且（👑 或 ≥95）；`×` 需机制拖后腿致败且面板尚可；`📖` 需赢局 + 55~70 分 + 非最佳 + 非机制最高 | ⚠️ 原生只有 **7 档**（`GradeTier`），缺 `📖 谱着` 与 `× 错失良机`，且映射是纯分数阈值（`DraftGrade.kt` 注释已承认） | 扩为 9 档 `GradeTier`；`gradeOf(score, result, isStarPlayer, objectiveLeader, objectiveWeak, kdRatio, damageShare)` 完整移植 |
| 敌方镜像：`result` 取反、比分镜像（2:0↔0:2）、同一套评分 | ❌ 缺失 | `flipResult()` / `flipScore()` |
| 逐级揭晓：按我方→敌方顺序、按「得分展示间隔」（0.2~2.0s，默认 0.8s）逐个亮出角标，只揭晓有评级的人 | ❌ 缺失 | `LaunchedEffect(rated) { rated.forEachIndexed { i, p -> delay(step); revealed = i+1; playSfx(p) } }`；点击跳过用 `coroutineScope.cancel()` |
| `!!` 特效三件套：卡片斜向流光 900ms + 角标能量波纹 850ms + 瞬时闪光 520ms + 顶部播报条 2s（点击滚动到该卡片） | ❌ 缺失 | `Animatable` + `graphicsLayer(translationX)` 扫光；`Box` 双层 `scale + alpha` 波纹；播报条用 `Surface(shape = CircleShape)` + `AnimatedVisibility` |
| 评级说明弹窗：9 档符号 + 名称，一行一档，独立一层（关闭只收自己） | ❌ 缺失 | 嵌套 `AlertDialog`（M3 官方，`properties = DialogProperties(usePlatformDefaultWidth = false)` 或用 `BasicAlertDialog`） |
| 顶部对局总览：我方均分 vs 敌方均分（双色方块）+ 本局出现过的档位汇总（符号 + 数量） | ❌ 缺失 | `Row` 两个 `Surface(color = allyColor.copy(alpha=.1f), border = …)` + `FlowRow` 档位 chip |
| 音效：每个评级可配独立自定义音频，未配则跟随全局预设（预设只在 `!!` 出声）；复盘页内有静音开关 | ⚠️ 原生有 `reviewSfxByTier` + 音量 + 自定义 Uri，但**无复盘页内静音开关**、无「预设只在 !! 出声」的约束 | `IconToggleButton(Icons.Rounded.VolumeUp / VolumeOff)`；播放策略在 `SfxPlayer` 外层加 `if (grade == BRILLANT || hasCustom)` |
| 未录入数据的英雄：不给虚假低分，角标显示「未录入」虚线框 + 「这一局没填战绩，暂不评级」 | ❌ 缺失 | `OutlinedCard(border = BorderStroke(1.dp, dashed))`（`PathEffect.dashPathEffect`） |
| 底部「编辑战绩」→ 关复盘 → 开保存抽屉 → 存完自动回复盘重算 | ❌ 缺失 | 路由/状态机：`reviewId` 与 `editingRecord` 互斥切换 |

### 2.11 设置

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 分组式列表：外观 / 偏好 / 通用 三组，组内 3px 缝、首末 20px 圆角、无分割线 | ⚠️ 用 `ListItem` 平铺 + `HorizontalDivider` 分割线（违反旧版「不画分割线」原则，但符合 M3 常规） | 保持 `ListItem`，但把 `HorizontalDivider` 换成 `ListItem` 分组 + `Modifier.padding(vertical = 3.dp)`；或用 `ListItemDefaults` + `Card` 包组 |
| **外观**：4 档分段（自动/浅色/深色/纯黑）+ 深色主题色（已废弃）+ 色彩微染开关 + 5 个强调色预设 + 自定义调色盘（RGB + 透明度，`ThemeColorSheet`） | ⚠️ 已改为独立「主题」子页：4 档 `SegmentedButton` + 4 种 `PaletteStyle` + 8 个 `SeedColor` 圆环 | **方案已优于旧版**（MaterialKolor HCT 生成，符合 `AGENTS.md`）；建议保留，不再回迁微染/自定义 RGB |
| **BP 与复盘设置** → 批量屏蔽（多选列表 + 搜索 + 已选计数 + 清空）、隐藏已屏蔽开关 | ❌ 完全缺失 | 子页 `Scaffold` + `LazyColumn` + `ListItem(trailingContent = Checkbox)` + 顶部 `SearchBar`；`TopAppBar` 显示「已选 N 名」 |
| 得分展示间隔（滑块 0.2~2.0s，0.1 步进，`M3ExpressiveSlider`） | ⚠️ 语义不同：原生 `RatingInterval` 是「每 N 局展示一次评级」（5/10/20），旧版是「复盘揭晓每档间隔秒数」 | 两者都要：保留 `ratingInterval`（触发频率），新增 `revealInterval: Float`（揭晓节奏），用 `Slider(valueRange = 0.2f..2f, steps = 17)` |
| 复盘音效：预设（极限充能 / Pro 2025 / Pro 2026）+ 音量滑块（0~100）+ 9 档自定义音效（导入/试听/删除/跟随预设） | ⚠️ 有按评级 9 档预设 + 音量 `Slider` + 自定义导入（`OpenDocument` + 持久化 Uri），但**无试听、无删除、无「跟随预设」显式项** | 每档 `ListItem` 点击 → `ModalBottomSheet` 选项（None / 3 预设 / Custom / 导入）；试听用 `SfxPlayer.play()`；删除清 `reviewSfxCustomUris[tier]` |
| **数据与缓存**：数据源（内置/缓存/远程）+ 更新于 + 数据日期 + 总对局 + 最低段位 + 地图数 + 英雄数 + 「立即拉取最新数据」+ 结构化失败原因（超时/断网/限流/不可用/旧副本） | ❌ **整页缺失** | 新增 `DataSettingsScreen`：`ListItem` 展示快照字段 + `Button("立即拉取")` + `Snackbar` 展示 `PullResult` 分类文案 |
| 语言：锚定在「语言」行附近的浮层选单（非底部抽屉） | ⚠️ 用 `ModalBottomSheet` 单选列表 | `ExposedDropdownMenuBox`（M3 官方锚定浮层）更贴近旧版；或保留底部抽屉（可接受） |
| 触感 / 动画开关 | ✅ 原生新增（旧版无） | 保留 |
| 关于：开发者 / Discord / QQ / GitHub / 备份导出 / 备份导入 / 更新日志 / 引用 / 隐私政策 / 免责声明 | ⚠️ 只有 图标 + 版本 + 开发者 + Discord + QQ；**缺备份、更新日志、引用、隐私、免责** | 分组 `ListItem`：`应用与数据`（备份导出/导入）、`项目`（更新日志/引用/隐私）；免责声明用 `Text(bodySmall)` 置底 |
| 检查更新（设置页内按钮 + 结果文案 + 关于页入口） | ❌ 缺失 | 见 §2.13 |

### 2.12 数据层与后台同步（**整块缺失**）

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 首屏：IndexedDB 缓存 → 内置 JSON → 后台静默远端（SWR） | ❌ 只有 `assets/data/brawl_meta.json` 同步读盘，无缓存、无远端 | `MetaRepository`：`DataStore`/`File` 存「上次成功拉取的 JSON + updatedAt」；`init()` 先读缓存，无则读 assets，随后 `launch { silentCheck() }` |
| 内置文件 20s 超时、0 重试（重试等于重下 8.6MB） | ✅ assets 读盘无网络，天然满足 | 保持 |
| 远程 4 段链路（sha→jsDelivr / Raw / ghfast 反代 / jsDelivr@main），每段 15s、0 重试，失败记录 kinds | ❌ 缺失 | `MetaRemote.kt`：`OkHttp`/`HttpURLConnection` + `withTimeout(15_000)`；顺序固定；返回 `MetaChannel` + `ageSeconds`（读 `Age` 头） |
| `shouldReplaceMeta`：`schema_version` 不同则升版才换 → `updated_at` 比较 → 时间相同且无缓存才落盘 | ❌ 缺失 | 纯函数 `shouldReplaceMeta(incoming, current, hasCache)`，逐条移植（含 6 位微秒截断） |
| 手动 `pullNow`：区分 `latest / updated / stale(旧副本 h 小时) / failed(timeout|offline|blocked|unavailable)` | ❌ 缺失 | `sealed interface PullResult`；UI 按类型出文案（三语） |
| 数据日期：JSON `updated_at` → `generated_at` → `date` → HTTP `Last-Modified`，转本地 `YYYY-MM-DD` | ❌ 缺失（原生只显示 `dataDate`？实际未使用） | `resolveDataDate()` 移植；`BrawlMeta.updatedAt` 已有 |
| 内置兜底：远程全挂时仍可离线使用 | ✅ 天然满足（assets） | 保持 |
| 缓存写入失败降级为「仅本次会话有效」并如实告知 | ❌ 缺失 | `PullResult.updated(persisted: Boolean)` |

### 2.13 版本更新检查

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 双通道：`version.json`（复用 4 段链路，可下发 apkUrl / 镜像前缀 / QQ 群链接 / notes）→ GitHub Releases API 兜底 | ❌ 完全缺失 | `UpdateChecker.kt`：先 `fetchRepoJson(APP_MANIFEST_REF)`，失败再 `api.github.com/repos/.../releases/latest` |
| 启动静默检测（5~6s 超时、1 次重试、失败一律当无更新） | ❌ 缺失 | `LaunchedEffect(Unit) { launch { check() } }`，异常吞掉 |
| 「忽略此版本」持久化，同版本不再自动弹窗（但底栏红点保留） | ❌ 缺失 | `DataStore` 存 `ignoredVersions: Set<String>`；`BadgedBox(badge = { Badge() })` 挂在设置 Tab |
| `UpdateDialog`：版本号、发布日期、notes（Markdown 轻量清洗）、「前往 GitHub 下载」、「备用下载（镜像）」、「稍后」、「忽略此版本」 | ❌ 缺失 | `AlertDialog`（`confirmButton` = 下载，`dismissButton` = 稍后）+ `TextButton("忽略此版本")`；notes 用 `Text(whiteSpace = LineBreak)` |
| 下载走系统浏览器（`openExternal`）+ 镜像前缀拼接 | ❌ 缺失 | `Intent(ACTION_VIEW)`；`mirrorDownloadUrl(prefixes, apkUrl)` |
| QQ 群链接可被远程热更新（老版本 App 也能换新群） | ❌ 缺失（硬编码 `AboutScreen.kt` 常量） | 远程清单里的 `qqGroupUrl` 覆盖本地常量；`AboutScreen` 改为接收参数 |

### 2.14 备份

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 导出：战绩 + 5 项偏好 → `chesstars-backup-YYYY-MM-DD.json`，`schema` + `version` + `exportedAt` + `appVersion` | ❌ 完全缺失 | `ActivityResultContracts.CreateDocument("application/json")` + `ContentResolver.openOutputStream` |
| 导入：先 `parseBackup` 纯校验（json / schema / version / records 四类失败），**一个字都不写** | ❌ 缺失 | `parseBackup(raw): BackupParseResult` 纯函数 |
| 导入即覆盖（不是合并），成功后重载应用 | ❌ 缺失 | 覆盖 DataStore 后 `activity.recreate()` |
| 偏好逐项兜底（旧版本文件少字段不整份拒绝） | ❌ 缺失 | `readBackupPrefs()` 逐字段 `?:` 默认值 |
| 记录必须整体合法，否则拒绝（防止静默清空） | ❌ 缺失 | `if (raw.records.isNotEmpty() && parsed.isEmpty()) return records 错误` |

### 2.15 图标与静态资源

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 英雄头像 108 张 `public/brawlers/{id}.png` | ✅ `assets/brawlers/*.png` 108 张已就位 | 保持 `BrawlerAvatar`（LruCache 已实现） |
| **地图缩略图 27 张** `public/maps/{slug}.png`（`mapSlug()`：小写、去撇号、非字母数字压连字符） | ❌ **完全缺失**（`assets/` 下无 `maps/`） | 复制到 `assets/maps/`，文件名按 `mapSlug()` 生成；`MapThumb` 用 `BitmapFactory.decodeStream(assets.open(...))` + LruCache |
| **模式图标 6 张** `public/modes/{mode}.png`（bounty/brawlBall/gemGrab/heist/hotZone/knockout） | ❌ **完全缺失**（`assets/` 下无 `modes/`） | 复制到 `assets/modes/`；`ModeIcon` 失败时退回模式色圆点（`Box(size = size*0.5f, background = modeColor, CircleShape)`） |
| 功能图标全部来自 `lucide-react`（Ban / Swords / Flame / Crown / User / Pencil / Trash2 / Volume2 / Info / BookOpen / ChevronDown / ArrowLeft / RotateCcw / Undo2 / EyeOff / Search / X / Check / Loader2 / RefreshCw / Save / ClipboardCheck / BarChart3 / ShieldAlert / Map / History） | ⚠️ 已用 `material-icons-extended` 覆盖大部分（`RestartAlt`/`Map`/`Check`/`Search`/`Close`/`DeleteOutline`/`DeleteSweep`/`History`/`Palette`/`Language`/`Schedule`/`BarChart`/`VolumeUp`/`Vibration`/`Animation`/`ChevronRight`/`Person`/`Forum`/`Groups`） | 需补齐映射（见 §5.3），**不得自绘或引位图功能图标** |
| 稀有度 7 档配色（`#68FD58` / `#5AB3FF` / `#D850FF` / `#FE5E72` / `#FFF11E` / `#2DD4BF`） | ❌ 缺失（原生无稀有度概念） | `Rarity` 枚举 + `color: Long`；分区卡片用 `color.copy(alpha = .14f)` |
| 职业 7 色（`#F97316` / `#EF4444` / `#38BDF8` / `#A855F7` / `#EC4899` / `#14B8A6` / `#22C55E`） | ❌ 缺失（原生职业 chip 走主题色） | `BrawlerClass.color: Long`；**注意 `AGENTS.md` 禁硬编码色值散落**——集中放 `TeamColors.kt` 同级的 `SemanticColors.kt` 并注明「业务语义色，不随主题变」 |
| 阵营色（蓝 `#3B82F6` / 红 `#EF4444`） | ✅ `TeamColors.Ally/Enemy` 已有 | 保持 |
| 评级 9 档配色（Chess.com 记谱习惯：青蓝/蓝/亮绿/淡绿/棕/黄/橙/浅红/深红） | ⚠️ 原生 `GradeTier` 无颜色 | `GradeTier.color` + `containerColor`；集中定义，不散落 |
| 音效 3 个 mp3（brilliant / pro-2025 / pro-2026） | ✅ `res/raw/sfx_hypercharge / sfx_pro_2025 / sfx_pro_2026` 已就位 | 保持 |
| 地图名 slug 映射（`mapSlug()`） | ❌ 缺失 | 移植 `mapSlug()` 到 `MapAssets.kt`（纯函数，可单测） |

### 2.16 主题系统

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 4 档外观（system/light/dark/oled），OLED 恒定 `#000000` | ✅ `ThemeMode` 4 档 + `isAmoled` | 保持 |
| 色彩微染：卡片/底板/浮层按 accent 掺 5%~9%，`color-mix` 实现 | ⚠️ 已由 MaterialKolor 整体重算色板替代（**更彻底，符合规范**） | 不回迁；文档注明「微染概念由 HCT 色板取代」 |
| 5 个强调色预设（mint/sky/violet/amber/sakura）+ 自定义 RGB+Alpha | ⚠️ 8 个 `SeedColor` 预设，无自定义取色器 | 可选增量：`SeedColor.Custom(argb)` + 颜色选择器（M3 无官方取色器，需第三方或 HSV 滑块 + `Slider`） |
| 浅色主题下档位色压深 0.42（`themeAccent`），否则传奇黄在近白底上看不清 | ❌ 缺失 | `fun Long.forSurface(isDark: Boolean): Color`：浅色时 `* 0.42`；用于稀有度/职业/模式色 |
| 状态栏/导航栏透明 + 图标明暗跟随主题 | ✅ `enableEdgeToEdge` + `SystemBarStyle` 已实现 | 保持 |
| 首屏不闪：`index.html` 内联脚本先落 `data-theme` | — （原生天然无闪烁） | 不需要 |

### 2.17 手势、动效与横屏

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| 侧滑返回：仅左侧 28px 起手禁区、1:1 跟手、30% 或轻扫提交、轴向锁 8px | ⚠️ 依赖系统返回手势（Android 13+ 预测性返回），无自定义 | **不建议自绘**：系统预测性返回已提供缩放/圆角预览，自绘会重影（旧版文档亦如此判断） |
| 横屏双栏：左 43%（min 220 / max 350）BP 台 + 右英雄池通栏 | ❌ 完全缺失（横屏仍单列） | `BoxWithConstraints { if (maxWidth > maxHeight) Row { Aside(weight .43f); Pool(weight 1f) } else Column { … } }` |
| 横屏左栏：40dp 单行地图条（缩略图 30 + 译名 + 模式图标 + 模式名 + ChevronDown）+ 全屏开关 | ❌ 缺失 | `ListItem` 紧凑版或自定义 `Row(height(40.dp))` |
| 横屏 3 行槽位弹性等分（`flex-1` 不截断）+ 撤回/重置钉底 | ❌ 缺失 | `Column` + 每行 `Modifier.weight(1f)` |
| 全屏横屏锁（Capacitor ScreenOrientation） | ❌ 缺失 | `activity.requestedOrientation = SCREEN_ORIENTATION_LANDSCAPE`（或 `SENSOR_LANDSCAPE`），退出恢复 `UNSPECIFIED` |
| 矮视口（`max-height: 660px` 竖屏）压紧：槽高 44、Ban 上限 32、操作行 34 | ❌ 缺失 | `LocalConfiguration.current.screenHeightDp < 660` → 尺寸分支 |
| 动效词典：进场 `cubic-bezier(.22,1,.36,1)` 220~300ms、退场 170~185ms、落子 220ms `scale .8→1.04→1`、抽屉 300/180ms | ⚠️ 只有 `NavHost` 默认 8% 位移淡入 | `spring(dampingRatio = 0.85f, stiffness = 380f)` 近似 spatial spring；落子用 `animateFloatAsState` + `keyframes` |
| `prefers-reduced-motion` 全部降级 | ⚠️ 无 | 读 `Settings.Global.ANIMATOR_DURATION_SCALE == 0` 或系统「移除动画」→ 全部 `snap()` |
| 横向控件手势隔离（`stopPropagation` + `touch-action: pan-y`） | — | Compose 天然由子组件消费事件，无需额外处理；但 `HorizontalPager` 内的 `LazyRow` 需 `nestedScroll` 正确传递 |

### 2.18 三语文案

| 旧版现有机制 | 当前原生版现状 / 缺失项 | 原生 Compose 重构方案 |
| --- | --- | --- |
| `zh-CN.json` / `zh-TW.json` / `en.json` 同 key 同序同语义，约 330 条 | ⚠️ `strings.xml` 三套各 95 条 | 按模块分批补齐；**新增任何文案必须同时改三套**（`AGENTS.md` §3 硬约束） |
| 英雄/地图/模式译名来自数据（`meta.brawlers[].names`），不写进 i18n | ✅ `brawlers.json` / `maps.json` / `modes.json` 含 `en/zhCN/zhTW`，`LocalizedNames.forLanguageTag()` 已实现 | 保持（数据驱动，新增英雄无需改文案） |
| 引擎理由/标签文案通过 `EngineI18n` 注入，不反向依赖 UI | ⚠️ 原生 `DraftScoring` 无文案（无 reasons） | 移植时用 `ScoreReason(textRes: Int, args: List<Any>, delta: Double?)`，由 UI 层 `stringResource`；**不要让引擎依赖 `Context`** |
| 语言切换需重启生效（`attachBaseContext` 包裹） | ✅ `withAppLanguage` + `ProvideAppLocale` 已实现 | 保持 |

---

## 3. 关键机制细节补充

### 3.1 蛇形顺位与槽位流转（必须精确复刻）

```
PICK_SEQUENCE = [ally, enemy, enemy, ally, ally, enemy]
sideOfPick(n) = firstPick == enemy ? 镜像(PICK_SEQUENCE[n-1]) : PICK_SEQUENCE[n-1]

先手=蓝：ally=[1,4,5]  enemy=[2,3,6]
先手=红：ally=[2,3,6]  enemy=[1,4,5]
```

`nextSlot()` 四段优先级：
1. `active.kind == ban` 且还有空 Ban 槽 → 第一个空 Ban 槽
2. 从第 `totalPicked+1` 手起按序列找第一个未满的阵营
3. 序列走完但仍有空位（用户手动跳选）→ 补任意空 Pick 槽
4. 再补空 Ban 槽 → 全满返回 `null`

> 原生 `nextEmptySlot()` 只实现了第 2 段，缺 1/3/4 段。Ban 阶段接入后必须整体替换。

### 3.2 对位色条三态（`CounterLight`）

| 档位 | 判定 | 旧版色 | 语义 |
| --- | --- | --- | --- |
| `good` | `delta ≥ +1.5pp` | `bg-green-500` | 优势 |
| `bad` | `delta ≤ −1.5pp` | `bg-red-500` | 劣势 |
| `even` | `|delta| < 1.5pp`（**有数据**） | `bg-amber-400` | 均势 |
| `none` | 三层查表全未命中 | `bg-press`（深灰） | 无数据 |

**`even` 与 `none` 必须可区分**——v5 后端取消均势剪枝，命中里大量是 ±1pp 条目，渲染成空白等于谎报数据缺失。

### 3.3 分数配色分档（`baseScoreColor`）

v5 起 `score` 是跨图统一标尺（中位数约 27），分档线必须跟随：

| 区间 | 语义 | 色 |
| --- | --- | --- |
| ≥ 65 | 头部主力 | 亮绿 `#22C55E` |
| 55~65 | 常规主力 | 天蓝 `#38BDF8` |
| 40~55 | 可用但有短板 | 常规浅灰 |
| < 40 | 冷门/劣势 | 暗灰（弱化不报警） |

> ⚠️ 原生 `DraftComponents.kt` 用的是 `GradeHighlight = 58` + 7 档符号，与旧版口径不同。迁移时应统一到上表。

### 3.4 数值展示口径

- 出场率 `formatPickRate`：`≤0 → "0%"`；`<0.1% → "<0.1%"`；`<1% → 一位小数`；`≥1% → 取整`
- 大数值 `formatBigNumber`：中文 `万` / 繁中 `萬` / 英文 `k`，1 位小数
- 战绩录入：`null` ≠ `0`；「万」单位 `8.02 ↔ 80200`；金库伤害是唯一按万录入的模式指标
- K/D：算分用平滑 `(k+0.5)/(d+1)`，展示用真实 `k/d`（0 死显示 `∞`，0/0 显示 `0.00`）

### 3.5 保存指纹与幂等

旧版用 `draftSignature(draft)`（地图+模式+先手+Ban+双方选人 的 JSON）判断「这一局是否已保存」，换图/改人后按钮自动回「保存到历史对局」，避免同一 BP 存两条。

原生用 `sessionId`（UUID）做幂等键：**语义不同**——旧版允许「改人后另存一条」，原生「同 id 覆盖」。迁移建议：保留 `sessionId` 幂等（更安全），另加 `signature` 只用于 UI 按钮文案切换。

---

## 4. 缺失项分级清单

### P0 — 阻断（不做则功能不成立）

| # | 缺失项 | 影响面 |
| --- | --- | --- |
| 1 | **Ban 阶段整体**（6 槽模型、空 Ban、Ban 推荐、Ban 池剔除口径、Ban 分算法） | BP 面板核心，旧版一局 BP 的前半程 |
| 2 | **复盘引擎**（9 档、画像权重、场均归一化、敌方镜像） | 「复盘详情」链路终点，当前只有 7 档草稿评级 |
| 3 | **战绩数据模型字段不足**：无 `score`（2:0 等）、无 `allyStats/enemyStats`（K/D/伤害/治疗/承伤/模式指标）、无 `bans`、无 `firstPick`、无 `isSelf/isStarPlayer` | 复盘引擎无输入；保存抽屉无处落库 |
| 4 | **地图缩略图 + 模式图标资源**（27 + 6 张） | 地图选择页、顶栏地图卡、战绩卡片、复盘头部全部依赖 |
| 5 | **`rankPicks` 只遍历该图有数据的英雄** | 新英雄/冷门图直接「消失」，用户会认为漏数据 |

### P1 — 核心体验（缺则明显不完整）

| # | 缺失项 |
| --- | --- |
| 6 | 选图独立页（模式分组 + 手风琴 + 缩略图网格） |
| 7 | 高优先推荐 Top12 分区 + 稀有度分栏 |
| 8 | 3×3 / 3 格对位色条（槽位中轴 + 英雄格左侧） |
| 9 | 长按对位弹窗（`brawlerMatchups` + 双向边合并） |
| 10 | 算分明细弹窗（`ScoreBreakdown` + 理由文案 + 对位明细） |
| 11 | 先手前置态（蓝先/红先大按钮 + 禁录） |
| 12 | 撤回栈 + 重置（保留地图/先手） |
| 13 | 保存/编辑抽屉（比分胶囊 + 6 项战绩 + 万/准确 + 我/最佳 + 金标） |
| 14 | 复盘浮层（逐级揭晓 + `!!` 特效 + 评级说明 + 播报条） |
| 15 | 数据与缓存页 + 远程同步（4 段链路 + SWR + 手动拉取 + 数据日期） |
| 16 | 版本更新检查（version.json + Releases 兜底 + 忽略版本） |
| 17 | 备份导出/导入 |

### P2 — 打磨与一致性

| # | 缺失项 |
| --- | --- |
| 18 | 屏蔽名单（批量屏蔽 + 隐藏开关 + 卡片角标） |
| 19 | 横屏双栏 + 全屏横屏锁 + 矮视口压紧 |
| 20 | 一级 Tab 横滑（`HorizontalPager`） |
| 21 | 预测性返回视觉（缩放 + 圆角 + 遮罩） |
| 22 | 关于页补齐（备份入口 / 更新日志 / 引用 / 隐私 / 免责） |
| 23 | 复盘页内静音开关、音效试听/删除 |
| 24 | 稀有度/职业/评级语义色集中定义（当前职业 chip 走主题色） |
| 25 | 浅色主题下档位色压深（`themeAccent`） |
| 26 | 双返回退出提示（Toast「再滑一次退出应用」） |
| 27 | 地图 slug 映射与缩略图兜底块（渐变 + 网格 + 图标） |

---

## 5. 资源迁移清单

### 5.1 需复制的二进制资源

| 源 | 目标 | 数量 | 备注 |
| --- | --- | --- | --- |
| `D:\brawl-draft-app\public\maps\*.png` | `app/src/main/assets/maps/*.png` | 27 | 文件名已是 slug（`hard-rock-mine.png`），无需改名 |
| `D:\brawl-draft-app\public\modes\*.png` | `app/src/main/assets/modes/*.png` | 6 | `bounty / brawlBall / gemGrab / heist / hotZone / knockout` |
| `public/brawlers/*.png` | `assets/brawlers/*.png` | 108 | ✅ 已存在 |
| `public/data/brawl_meta.json` | `assets/data/brawl_meta.json` | 1 | ✅ 已存在（8.96 MB） |
| `src/assets/sfx/*.mp3` | `res/raw/*.mp3` | 3 | ✅ 已存在 |

### 5.2 需移植的纯函数（可直接翻译为 Kotlin，便于单测）

| 旧版 | 建议 Kotlin 位置 |
| --- | --- |
| `utils/pool.ts`（`buildBrawlerPool` / `rankMap` / `TOP_PICK_COUNT`） | `data/engine/BrawlerPool.kt` |
| `utils/display.ts`（`baseScoreColor` / `orderTag` / `formatPickRate` / `formatBigNumber` / `themeAccent` / `raritySectionStyle`） | `ui/display/DisplayFormat.kt`（纯函数部分） |
| `data/rarity.ts`（`RARITY_ORDER` / `RARITY_META` / `RARITY_BY_ID`） | `data/model/Rarity.kt`（可由 `scripts/gen-rarity.mjs` 生成 JSON 后打包） |
| `data/brawlerProfile.ts` 的 `CLASS_COLOR` / `CLASS_ORDER` | `ui/theme/SemanticColors.kt` |
| `utils/mapImage.ts` 的 `mapSlug` | `ui/image/MapAssets.kt` |
| `services/matchHistoryStore.ts` 的 `normalize*` / `objectiveKindOf` / `parseWanInput` / `formatWanInput` / `sanitizeWanTyping` / `draftSignature` | `data/history/MatchNormalizer.kt` |
| `services/reviewEngine.ts` 全部 | `data/review/ReviewEngine.kt` |
| `services/metaRemote.ts` 的 `shouldReplaceMeta` / `parseUpdatedAt` / URL 构造 | `data/meta/MetaRemote.kt` |
| `services/backupStore.ts` 全部 | `data/backup/BackupStore.kt` |
| `utils/version.ts`（`isNewerVersion` / `normalizeVersion`） | `data/update/VersionCompare.kt` |

### 5.3 功能图标映射（lucide → material-icons-extended）

| 旧版（lucide） | 原生（`Icons.Rounded.*`） | 用途 |
| --- | --- | --- |
| `Ban` | `Block` | 空 Ban 入口 |
| `Swords` | `SportsKabaddi` / `Swords`（extended 有） | 敌方推荐标题 |
| `Flame` | `LocalFireDepartment` | 我方推荐标题 |
| `Crown` | `EmojiEvents` | 「最佳」标记 |
| `User` | `Person` | 「我」标记 |
| `Pencil` | `Edit` | 编辑战绩 |
| `Trash2` | `DeleteOutline` | 删除 |
| `Volume2 / VolumeX` | `VolumeUp / VolumeOff` | 复盘静音 |
| `Info` | `Info` | 评级说明 |
| `BookOpen` | `MenuBook` | `📖` 谱着 |
| `ChevronDown` | `KeyboardArrowDown` | 手风琴 / 地图条 |
| `ArrowLeft` | `ArrowBack`（AutoMirrored） | 返回 |
| `RotateCcw` | `RestartAlt` | 重置 |
| `Undo2` | `Undo` | 撤回 |
| `EyeOff / Eye` | `VisibilityOff / Visibility` | 屏蔽 |
| `Search` | `Search` | 搜索 |
| `X` | `Close` | 关闭 |
| `Check` | `Check` | 选中 |
| `Loader2` | `CircularProgressIndicator` | 加载 |
| `RefreshCw` | `Refresh` | 重试 / 拉取 |
| `Save` | `Save` | 保存 |
| `ClipboardCheck` | `FactCheck` | 已保存 |
| `BarChart3` | `BarChart` | 复盘 |
| `ShieldAlert` | `Shield` / `Warning` | 劣势对位 |
| `Map` | `Map` | 地图兜底 |
| `History` | `History` | 空态 |
| `Palette` | `Palette` | 主题 |
| `Language` | `Language` | 语言 |
| `Schedule` | `Schedule` | 间隔 |
| `Vibration` | `Vibration` | 触感 |
| `Animation` | `Animation` | 动画 |
| `ChevronRight` | `ChevronRight` | 二级入口 |
| `Forum / Groups` | `Forum / Groups` | 社区 |
| `DeleteSweep` | `DeleteSweep` | 清空 |

---

## 6. 数据模型字段对照

### `MatchRecord`

| 旧版字段 | 类型 | 原生对应 | 差异 |
| --- | --- | --- | --- |
| `id` | `string`（时间戳36进制-随机） | `id: String`（UUID） | 格式不同，均可 |
| `createdAt` / `updatedAt` | `number` | `timestamp: Long` | ❌ 缺 `updatedAt` |
| `mapId` | `string` | `mapName: String` | 命名不同，语义一致 |
| `mode` | `string` | `mode: String` | ✅ |
| `firstPick` | `'ally' \| 'enemy'` | `allyFirst: Boolean` | 语义等价 |
| `bans` | `string[]`（已剔空 Ban） | — | ❌ **缺失** |
| `allyPicks` / `enemyPicks` | `MatchPick[]`（含 `pickOrder` 1-6） | `allyPicks: List<Int>` | ❌ 缺 `pickOrder` |
| `result` | `'pending' \| 'win' \| 'loss'` | `MatchResult` 同 | ✅ |
| `score` | `'2:0' \| '2:1' \| '1:2' \| '0:2' \| null` | — | ❌ **缺失** |
| `allyStats` | `MatchStat[]`（kills/deaths/damage/healing/damageTaken/objectiveValue/isSelf/isStarPlayer，均可 null） | — | ❌ **缺失** |
| `enemyStats` | `EnemyStat[]`（同上，无 isSelf） | — | ❌ **缺失** |

> 原生 `pickScores: List<Double>` + `gradeScore: Double` 是**旧版没有的字段**（草稿动态分评级）。迁移时建议保留（作为「选人质量」独立于「赛后表现」），但不要用它替代复盘评级。

### `AppSettings`（原生） vs 旧版偏好键

| 旧版键 | 语义 | 原生字段 | 状态 |
| --- | --- | --- | --- |
| `brawl.draft.themeMode` | 4 档外观 | `themeMode: ThemeMode` | ✅ |
| `brawl.draft.monetEnabled` | 色彩微染 | — | 由 MaterialKolor 取代 |
| `brawl.draft.accentColor` | 强调色预设 | `seedColor: SeedColor` | ✅ 语义迁移 |
| `brawl.draft.customAccent` | 自定义 RGB+A | — | 缺失（P2） |
| `langs` | 语言 | `language: AppLanguage` | ✅ |
| `brawl.draft.prefs.hideBlocked` | 隐藏已屏蔽 | — | ❌ 缺失 |
| `brawl.draft.blockedBrawlers` | 屏蔽名单 | — | ❌ 缺失 |
| `brawl.draft.prefs.sfxVolume` | 音效音量 0~100 | `reviewSfxVolume: Float` 0~1 | ✅ 单位不同 |
| `brawl.draft.prefs.revealInterval` | 揭晓间隔 0.2~2s | — | ❌ 缺失（`ratingInterval` 是另一件事） |
| `brawl.draft.prefs.exactStatMode` | 万/准确录入 | — | ❌ 缺失 |
| 每档自定义音效（IndexedDB Blob） | 9 档独立音频 | `reviewSfxCustomUris: Map<GradeTier, String>` | ✅ 方案更优（Uri 持久化授权） |
| `chesstars.update.ignored` | 已忽略版本 | — | ❌ 缺失 |
| 无 | 每 N 局展示评级 | `ratingInterval: RatingInterval` | ✅ 原生新增 |
| 无 | 战绩精度（精确/大致） | `historyDisplayMode` | ✅ 原生新增 |
| 无 | 触感 / 动画开关 | `hapticsEnabled` / `animationsEnabled` | ✅ 原生新增 |

---

## 7. 建议实施顺序（待确认后执行）

按「数据模型 → 引擎 → 交互 → 资源 → 外围」排列，每步保证 `assembleDebug` 通过：

1. **数据模型扩容**：`MatchRecord` 补 `score` / `bans` / `firstPick` / `allyStats` / `enemyStats` / `pickOrder`；`MatchNormalizer` 归一化（含 `null ≠ 0`、万单位、自洽校验）
2. **资源落位**：27 地图缩略图 + 6 模式图标 → `assets/`；`MapAssets.mapSlug()` + `ModeIcon` 兜底
3. **Ban 阶段**：`DraftSession.bans` + `nextSlot()` 四段 + `banScoreOf` / `banRecommendations` + Ban 槽 UI + 空 Ban 入口
4. **BP 面板重构**：先手前置态 → Top12 分区 → 稀有度分栏 → 槽位顺位角标 → 3 格色条 → 撤回/重置
5. **对位与明细**：`brawlerMatchups` → 长按 `ModalBottomSheet` → `ScoreBreakdown` 明细页
6. **复盘引擎**：`ReviewEngine.kt` + 9 档 `GradeTier` + 单元测试（对齐旧版 `reviewEngine.test.ts` 的用例）
7. **保存/编辑抽屉**：比分胶囊 + 战绩录入 + 万/准确 + 我/最佳 + 金标 + 脏检查
8. **复盘浮层**：逐级揭晓 + 音效 + `!!` 特效 + 图例 + 播报条
9. **数据同步**：`MetaRepository`（缓存 + SWR）+ `MetaRemote`（4 段链路）+ 数据与缓存页
10. **更新与备份**：`UpdateChecker` + `UpdateDialog` + 备份导出/导入
11. **打磨**：横屏双栏、`HorizontalPager`、预测性返回、屏蔽名单、关于页补齐

---

## 8. 待确认问题

1. **Ban 阶段是否必须**？旧版一局 BP 是「6 Ban + 6 Pick」，原生当前只有 6 Pick。若 Ban 不做，推荐视角与克制权重（`revealRatio`）都会失真。
2. **复盘引擎的输入从哪来**？需要用户手填 6 人 × 6 项战绩（36 个数字），旧版靠「大致（万）」降低输入成本。是否接受这个录入负担，还是只做「我方 3 人 + 简版」？
3. **`pickScores` / `gradeScore`（草稿动态分评级）是否保留**？它与赛后复盘评级是两套体系，同时展示可能让用户困惑。
4. **远程数据同步是否必做**？若只走 assets 内置数据，则每次数据更新都要发版；旧版是「发一次数据，所有旧版本立刻拿到」。
5. **横屏双栏是否必做**？它是旧版为「一屏看完 BP 台 + 英雄池」做的取舍，实现成本较高（`BoxWithConstraints` + 两套布局）。
6. **主题体系是否回迁微染/自定义 RGB**？当前 MaterialKolor 方案更符合 `AGENTS.md`，但旧版用户可能习惯 5 个粉彩强调色 + 透明度调色盘。
7. **`GradeTier` 扩到 9 档后，旧的 7 档数据如何兼容**？历史记录里的 `gradeScore` 是动态分均值，与复盘分数不同口径，需要明确是否重算。

---

_盘点完成时间：2026-11-29 · 仅盘点，未改动任何业务代码_

---

## 9. 阶段一实施记录（2026-11-29）

已完成：资源补齐、选图独立页、Ban 阶段、全量英雄池、Top12 + 稀有度分栏、3 格对位色条、
长按对位弹窗与算分明细、撤回栈与旋转持久化。`assembleDebug` 通过，APK 26.2 MB。

实施过程中对审计结论的**三处修正**，后续阶段请以此为准：

| 项 | 审计原文 | 实施口径 | 原因 |
| --- | --- | --- | --- |
| 地图缩略图数量 | 27 张 | **26 张** | `public/maps/` 里第 27 个条目是 `manifest.json`，不是图片。`brawl_meta.json` 的 26 张地图已 100% 覆盖（逐条比对无缺失） |
| 长按对位的数据源 | 移植 `collectEdges`（v3 Top-K 边 + 双向取负合并） | **直接用 v5 对称查表逐对取数** | Top-K 边需要 `MetaParser.parseMeta(includeMatchupEdges = true)`，会把 8.6 MB JSON 里近一半节点也解析出来；对称查表是同一份数据、覆盖更全，且天然满足 `lookup(A,B) == -lookup(B,A)` |
| `revealRatio` 与 Ban | 「将 Ban 数据接入 revealRatio」 | **Ban 明确不计入 revealRatio**，并加回归测试锁死 | 盲 Ban 不暴露阵容。若把 Ban 数算进「亮牌数」，第一手就会凭空多出克制权重。现在的实现是：Ban 进「剔除集」与独立的 Ban 评分通道，`revealRatio` 仍只数对手已选英雄——第一手恒为 0 |

新增文件：`data/model/Rarity.kt`、`data/engine/DraftModel.kt`、`data/engine/BrawlerPool.kt`、
`ui/image/AssetImages.kt`、`ui/screens/MapPickerScreen.kt`、`ui/screens/EngineStates.kt`、
`ui/screens/draft/DraftSheets.kt`、`ui/theme/SemanticColors.kt`、
`app/src/test/java/.../DraftScoringTest.kt`（4 条回归用例，全绿）。

未做（属阶段二/三）：复盘引擎、战绩数据模型扩容、保存/编辑抽屉、数据同步、更新检查、备份、
屏蔽名单、横屏双栏、一级 Tab 横滑、预测性返回视觉。

---

## 10. 阶段二实施记录（2026-11-29）

已完成：990 行复盘引擎、9 档评级、战绩模型扩容与向后兼容、录入抽屉、复盘浮层、战绩页升级。
`assembleDebug` 通过（APK 26.4 MB），`testDebugUnitTest` 12/12 通过（新增 7 条复盘用例）。

### 10.1 复盘引擎规则对齐

| # | 规则 | 旧版 | 原生 | 状态 |
| --- | --- | --- | --- | --- |
| 1 | 场均归一化 | 2:0/0:2 → 2 局，2:1/1:2 → 3 局 | `MatchScore.games` 同口径 | ✅ |
| 2 | 英雄画像 | 6 类 + 覆盖表 + 职业兜底 | 6 类 + 28 条覆盖表（key 用 `Brawler.key`）+ 职业兜底 | ✅ |
| 3 | 模式权重 | 6 套 + gemGrab 默认 | 6 套 + `DEFAULT_WEIGHTS` | ✅ 逐值一致 |
| 4 | 画像系数 | 6 组 partial 覆盖 | `Map<W, Double>` 部分覆盖，语义等同 JS 展开 | ✅ |
| 5 | 金库刺客特例 | kill 1.15 / kd 1 / dmg 0.9 / obj 1.35 **覆盖**画像值 | 同（Map `+` 右覆盖左） | ✅ |
| 6 | 死亡惩罚 | 13，赏金/淘汰赛 18 | 同 | ✅ |
| 7 | 承伤 | 仅阵地坦 1 万 / 刺客 1.3 万；场均死亡 ≥3.5 剔除 | 同 | ✅ |
| 8 | 治疗 | 奶妈恒计；非奶妈 ≥22000 且 ×0.6 | 同 | ✅ |
| 9 | 队内占比 | 三人击杀+伤害齐全才启用，混合 28% | 同 | ✅ |
| 10 | 修正项 | 比分 +6/+3/0/−6、👑 +8、领跑 +2 上限 5（承伤只做金标） | 同 | ✅ |
| 11 | 金库拆箱 | 场均 ≥25000 或占比 ≥30% → 保底 58 + 死亡惩罚 ×0.6 | 同 | ✅ |
| 12 | 9 档评级 | 情境规则优先于分数阈值 | 同顺序：`!!` → `??` → `×` → `!` → `📖` → `★/✓/?!/?` | ✅ |
| 13 | 敌方镜像 | result 取反、比分镜像、同一套评分 | 同 | ✅ |
| 14 | 未录入 | 不评级、不产出指标 | 同 | ✅ |
| 15 | K/D | 算分 `(k+0.5)/(d+1)`；展示 `k/d`、0 死 `∞`、0/0 `0.00` | 同 | ✅ |

### 10.2 数据模型

`MatchRecord` 新增 `bans` / `allyPickOrders` / `enemyPickOrders` / `score` / `allyStats` / `enemyStats` / `updatedAt`；
`PlayerStat` 六项数值全部可空（`null` = 没填，`0` = 真的是 0）。
`HistoryRepository` 写入 schema v2，读取时缺失字段逐项兜底：没有小分的旧记录仍能显示、
没有顺位的旧记录按先手方现算、没有战绩行的旧记录按「未录入」处理。

### 10.3 与旧版的刻意差异

| 项 | 旧版 | 原生 | 原因 |
| --- | --- | --- | --- |
| 数值精度切换 | 大致（万）/ 准确（整数）双档 | **只做「万」** | 本阶段需求明确只要求万单位；双档需要额外的持久化偏好与切换控件，留到后续 |
| 揭晓跳过 | 点列表区立即全亮 | 未实现 | 揭晓间隔默认 0.8s，节奏本身很短，避免多一个隐式手势 |
| 复盘自动弹出 | 保存后自动进复盘 | 保存后进战绩页并直接打开复盘 | 复用同一入口，不额外造一条「浮层叠浮层」的路径 |

---

## 11. 阶段三实施记录（2026-11-29）

已完成：4 段降级数据同步 + SWR 缓存、版本更新检测、备份导出/导入。
`assembleDebug` 与 `assembleRelease` 均通过，`testDebugUnitTest` 26/26 通过。

### 11.1 数据链路

```
启动
├─ filesDir/meta/brawl_meta.cache.json（上次成功拉取的原始 JSON）→ source=cache
├─ assets/data/brawl_meta.json（断网零延迟兜底）                → source=builtin
└─ 进入界面后后台静默拉取
   ├─ GitHub Commit API 取 sha（4s）→ jsDelivr@<sha>   不可变引用
   ├─ GitHub Raw 直连（15s）                            不走分支缓存
   ├─ ghfast.top 反代同一份 Raw                         国内兜底
   └─ jsDelivr@main                                      可能 12h 旧副本，靠 Age 头识别
        ↓
   MetaDates.shouldReplace（schema_version → updated_at → hasCache）
        ↓ 命中才写缓存并热替换内存中的 MetaIndex
```

`MetaRepository` 是进程级单例，旋转屏幕不会重新解析 8.6 MB JSON；
解析放在 `Dispatchers.Default`，落盘放在 `Dispatchers.IO`，主线程全程不阻塞。

### 11.2 与旧版的差异

| 项 | 旧版 | 原生 | 原因 |
| --- | --- | --- | --- |
| 缓存介质 | IndexedDB | `filesDir` 单文件（临时文件 + 原子改名） | Android 没有 IndexedDB；单文件足够，且半截写入不会污染缓存 |
| 首屏阻塞 | 20s 超时等内置文件 | 直接读 assets，无网络 | 内置资产本地读取，不需要超时 |
| 手动拉取 | 返回 5 类结构化结果 | 同（NotReady / Latest / Updated / Stale / Failed×4） | ✅ 逐条对齐 |
| 版本检查 | version.json → Releases API | 同，外加「忽略此版本」持久化 | ✅ |
| 备份格式 | `schema/version/records/prefs` | 同，version=2，并**兼容 Web 版字段**（`mapId` / `allyPicks[].brawlerId` / `kills` 等长键） | 老用户从 Web 版迁移时不必手动改文件 |

### 11.3 构建状态

| 构建类型 | 结果 | 产物 | 说明 |
| --- | --- | --- | --- |
| `assembleDebug` | ✅ 通过 | `app-debug.apk` 26.4 MB | 可直接安装调试 |
| `assembleRelease` | ✅ 通过 | `app-release-unsigned.apk` 6.5 MB | R8 已执行（`minifyReleaseWithR8`），**未配置 signingConfig，产物未签名** |

R8 配置现状：`buildTypes.release.optimization { enable = true; packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**") }`。
实测 `mapping.txt` 中不含 `com.brawldraft.assistant`，即**应用自身代码不在优化范围内**，
只有 androidx / kotlin / kotlinx 被裁剪与重命名。DEX 里应用类保持原样（148 处符号），运行不受影响，
但这也意味着自己写的代码没有参与 shrink / optimize。若希望整包优化，把 `packageScope` 去掉或补上
`com.brawldraft.**` 即可（需回归验证，尤其是 `org.json` 手工解析与 Compose 反射边界）。
