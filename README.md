# CoPilot — 座舱 Agent 手机验证端

自己实现的 Agent Loop + Jetpack Compose UI，用来验证「座舱 Agent」在手机端的编排、工具协议、风险审批与可观测性。

当前是 **Mock 模式**：不依赖网络和 API Key，三条演示流程走确定性脚本，适合录 demo 和写面试材料。

## 当前状态

- `:agent-core`：纯 Kotlin/JVM，无 Android 依赖
  - Agent Loop（流式文本 + 多轮工具调用 + 最大步数保护）
  - 工具注册表、JSON Schema 工具描述
  - 风险分级与审批闸门（`RiskLevel` / `ApprovalGate`）
  - 会话历史与上下文裁剪（`AgentSession` / `ContextManager`）
  - 5 个 mock 工具：车况、空调、车窗、天气、日历
- `:app`：Compose Material 3 聊天界面
  - 流式输出、工具调用卡片、风险标签、审批弹窗、错误态
  - 三条建议问句
- 3 个单元测试通过（正常流程 / 拒绝写操作 / 行驶中开窗被拦截）
- `:app:assembleDebug` 构建通过
- ⚠️ 本机没有 AVD / 连接设备，**尚未在真机或模拟器上启动**；APK 已产出，可直接安装验证

## 快速开始

### Android Studio

1. 用 Android Studio 打开 `G:\work\projects\cockpit-agent`
2. JDK 17+（推荐 Android Studio 自带 JBR）
3. `compileSdk 36`、`minSdk 26`
4. 运行 `app` 配置

### 命令行

```bash
export JAVA_HOME="/c/Program Files/JetBrains/IntelliJ IDEA Community Edition 2024.2.3/jbr"
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows cmd：

```bat
set JAVA_HOME=C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2024.2.3\jbr
gradlew.bat :app:assembleDebug
```

依赖优先走阿里云镜像（见 `settings.gradle.kts`），国内网络更稳。

## 三条演示流程

| 输入 | 工具链 | 看点 |
|---|---|---|
| 明早送孩子上学，然后去机场 | `car_status` → `get_weather` → `calendar_create` | 多步规划 + 写操作审批 |
| 我有点冷 | `car_status` → `climate_set` | 可逆操作直接执行 |
| 把车窗打开透透气 | `car_status` → `window_control` | 安全关键操作：先审批，再被车速策略拦截 |

审批弹层会显示工具名、风险等级和完整参数；拒绝后 Agent 会明确说“没有创建/没有执行”，不会假装成功。

## 架构

```text
Compose UI (ChatScreen)
  │  UiItem / ChatUiState / StateFlow
  ▼
ChatViewModel
  │  ApprovalGate（把挂起的审批暴露给弹窗）
  ▼
AgentLoop (:agent-core)
  ├── LlmClient        Mock / Anthropic / OpenAI 兼容
  ├── ToolRegistry     car_status / climate_set / window_control / get_weather / calendar_create
  ├── ApprovalGate     按 ToolSpec.risk 决定是否暂停
  └── ContextManager   裁剪发给模型的历史
  ▼
AgentSession           完整会话历史（跨轮次复用）
```

模块职责：

- `agent-core`：可单测、可移植到 CLI / 座舱 / 平板。换掉工具实现和 LlmClient 即可复用。
- `app`：只依赖 `AgentEvent` 和 `UiItem`，不直接碰模型协议。

## 关键设计

1. **风险不只写在提示词里**：`ToolSpec.risk` 由 harness 统一判断，`IRREVERSIBLE` / `SAFETY_CRITICAL` 自动进入审批。
2. **审批不是唯一防线**：`window_control` 即使被批准，执行时仍会检查车速，行驶中直接拒绝。
3. **失败是数据**：工具异常/拒绝都以 `ToolResult(isError = true)` 回填，Agent 必须解释，不能假装成功。
4. **Mock 与真实模型同接口**：`MockLlmClient` 和未来的真实适配器都实现 `LlmClient.stream(...)`，UI 与 Loop 不改。
5. **上下文可控**：`ContextManager` 做保守裁剪，避免从孤立的 tool 消息开头。

## 真实模型接入（下一步）

1. 实现 `LlmClient` 的 SSE 适配器（OpenAI 兼容或 Anthropic Messages）。
2. 在设置页填 API Key，用 Android Keystore 加密后存 DataStore，**不要写进代码或仓库**。
3. 把 `DemoAgent.create` 里的 `MockLlmClient` 换成真实客户端，保留 mock 作为录屏兜底。

## 目录

```text
cockpit-agent/
├── agent-core/                          # 纯 Kotlin Agent 运行时
│   └── src/main/kotlin/com/leo/agent/core/
│       ├── model/                       # ChatMessage / ToolSpec / LlmClient / RiskLevel
│       ├── tool/                        # Tool / ToolRegistry / CarTools
│       ├── loop/                        # AgentLoop / AgentSession / ApprovalGate / ContextManager
│       ├── mock/                        # MockLlmClient
│       └── demo/                        # Prompts / DemoAgent
├── app/                                 # Compose UI
│   └── src/main/java/com/leo/cockpitagent/
│       ├── MainActivity.kt
│       └── ui/                          # ChatScreen / ChatViewModel / UiModels / theme
└── docs 见 ../notes/agent-app-spec.md
```

## 文档

- 详细规格（页面、工具 schema、风险策略、10 个评测场景）：`docs/agent-app-spec.md`
- 四周排期与 8 周计划映射：`docs/agent-app-4week-plan.md`

## Roadmap

- [ ] 真机跑通并修 UI 细节
- [ ] 真实 LLM 适配器（SSE）+ BYOK 设置页
- [ ] 语音输入 / TTS
- [ ] 记忆（偏好、常用地址）
- [ ] Inspector：原始消息、工具耗时、token 用量
- [ ] 车机横屏模式
- [ ] 10 场景评测与 demo 视频

## 已知限制

- 车控、天气、日历全部是内存 mock，不代表真实车辆行为。
- 没有真实 API Key，live 模式尚未联调。
- 没有无障碍自动化、没有多 Agent、没有 MCP 客户端（后续周次再加）。
