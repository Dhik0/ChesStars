# AGENTS.md

ChesStars Android 客户端开发规范。所有贡献者与自动化 Agent 在改动本仓库前必须先读本文件。

## 1. 技术栈边界

- 全项目仅使用 **Kotlin + Jetpack Compose**。
- **严禁创建任何 XML 布局文件**（`res/layout/**`）。`res/values`、`res/xml`、`res/drawable` 等资源目录不受此限。
- 不使用 View 体系、Fragment 布局、`RecyclerView`、`ViewPager` 等传统 UI 方案，也不引入第三方 UI 框架替代 Material 3。

## 2. 组件来源

- 所有 UI 控件必须直接调用 `androidx.compose.material3` 官方组件：`Slider`、`Switch`、`NavigationBar`、`ModalBottomSheet`、`Scaffold`、`TopAppBar`、`ListItem`、`SegmentedButton` 等。
- **禁止手搓模拟控件**：不得用 `Box` + `pointerInput` 自绘滑块、不得用 `Row` + `Icon` 拼装开关、不得用 `Surface` 伪造底部弹窗。官方组件缺少所需形态时，先查 `androidx.compose.material3` 与 `material3-adaptive-*` 是否已有实现。
- 图标统一取自 `androidx.compose.material.icons`（`material-icons-extended`），不自带位图图标充当功能图标。
- 主题与配色统一由 **MaterialKolor**（`com.materialkolor:material-kolor`）基于 HCT 色彩空间生成：`TonalSpot` / `Expressive` / `Neutral` 风格、色标（palette）与纯黑 AMOLED 主题。禁止在业务代码里散落硬编码颜色值。
- 依赖版本统一在 `gradle/libs.versions.toml` 声明，通过 version catalog 引用，禁止在 `build.gradle.kts` 中写死版本号。

## 3. 文案原则

- **极简文案**：凡是「图标 + 标题」已能自解释的设置项或列表条目，**严禁添加解释性副标题**（不得再挂一句 `supportingContent` / 说明文字）。
- 仅当缺少说明会导致误操作或产生歧义时，才允许补充副标题，并保持一句话。
- 所有界面文案必须同步维护三套 `strings.xml`：

  | 语言 | 路径 |
  | --- | --- |
  | 简体中文 | `app/src/main/res/values-zh-rCN/strings.xml` |
  | 繁体中文 | `app/src/main/res/values-zh-rTW/strings.xml` |
  | 英文（默认） | `app/src/main/res/values/strings.xml` |

  新增或修改任何一条文案，必须同时补齐三套，缺一不可。代码中不得硬编码用户可见字符串。

## 4. 系统特性

- 保持 Edge-to-Edge：`MainActivity` 中调用 `enableEdgeToEdge()`，状态栏与导航栏完全透明、无分割线；内容通过 `Scaffold` 的 `innerPadding` 与 `WindowInsets` 避让。
- 保持预测性返回手势：`AndroidManifest.xml` 的 `<application>` 必须保留 `android:enableOnBackInvokedCallback="true"`。

## 5. 构建与终端

- 构建命令：`.\gradlew.bat assembleDebug`。
- **PowerShell 终端命令严禁使用 `&&` 连接**。需要串联时逐条执行，或用 `;` 分隔（`&&` 在 Windows PowerShell 5.1 中会直接解析失败）。
- 提交前必须保证 `assembleDebug` 通过。

## 6. 本项目私有强制约束（优先于通用技能）

- **功能范围**：严禁脑补功能，严格按需求修改明确指定的页面与控件；严禁擅自新增未提及的设置项、筛选条件、底部弹窗或数据字段。删除功能时，必须同步清理相关 DataStore 字段、参数传递链及三套 `strings.xml` 中对应文案。
- **动态取色与令牌**：项目已集成 MaterialKolor。所有颜色必须从 `MaterialTheme.colorScheme` 获取，禁止硬编码 `Color(0xFF...)`；主卡片统一使用 `RoundedCornerShape(24.dp)`，主按钮与标签统一使用 `CircleShape`；动态变化的数字必须设置 `fontFeatureSettings = "tnum"`。
- **异步状态管理**：绑定异步 DataStore 的连续交互控件（尤其是 `Slider`）禁止直接将持久化流传入 `value`。必须在组件内部通过 `remember(currentValue) { mutableFloatStateOf(currentValue) }` 接管实时交互值，仅在 `onValueChangeFinished` 中写入持久化。
- **动效**：过渡动画时长严格控制在 150ms～250ms；底部主 Tab 使用 `HorizontalPager` 支持左右滑动切换；二级页面进出使用横向共享轴位移；列表项增删使用 `Modifier.animateItem()`。
- 以上项目私有约束与通用技能或建议冲突时，以本节为准；通用技能不得触发未被需求要求的构建配置、主题、依赖、页面结构或规则文件变更，也不得新增未要求的功能、设置与数据。
