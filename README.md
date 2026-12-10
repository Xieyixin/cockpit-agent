# CoPilot — 座舱 Agent 手机验证端

自己实现的 Agent Loop + MCP 工具协议 + A2UI 生成式 UI + Jetpack Compose UI，用来验证「座舱 Agent」在手机端的编排、工具调用、风险审批与可观测性。

当前模型是 **Mock**：不依赖网络和 API Key，三条演示流程走确定性脚本。工具层已经改为 **MCP 协议**：客户端通过 JSON-RPC 发现和调用工具。聊天页右上角还有 **A2UI** 演示：Agent 用声明式 JSON 描述界面，客户端用 Compose 原生组件渲染。

## 当前状态

- `:agent-core`：纯 Kotlin/JVM，无 Android 依赖
  - Agent Loop（流式文本 + 多轮工具调用 + 最大步数保护）
  - 工具协议、风险分级、审批闸门
  - 会话历史与上下文裁剪
  - 5 个 mock 工具：车况、空调、车窗、天气、日历
- `:mcp-core`：MCP 协议实现
  - JSON-RPC 2.0 消息、initialize / tools/list / tools/call
  - stdio 传输（每行一条 JSON，UTF-8）
  - `McpClient`、`McpServer`、`McpToolAdapter`
  - 客户端风险策略：已知工具白名单，未知工具默认需审批
- `:mcp-server`：独立 MCP Server
  - 通过 stdio 暴露 5 个模拟车控工具
  - 可用 MCP Inspector / 其他 MCP 客户端验证
- `:a2ui-core`：A2UI v0.9.1 协议子集
  - 四类消息解析、JSON Pointer 数据模型、`formatString`、action 构造
  - 纯 Kotlin/JVM，7 个单元测试
- `:app`：Compose Material 3 聊天界面
  - 启动时连接进程内 MCP Server，完成握手和工具发现
  - 流式输出、工具调用卡片、风险标签、审批弹窗、MCP 状态徽标
  - A2UI 演示页：内置空调面板 JSONL 流式渲染、双向绑定、动作回传
- 测试：`agent-core` 3 个、`mcp-core` 4 个、`a2ui-core` 7 个，全部通过
- `:app:assembleDebug` 构建通过（v0.3.0）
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

### 独立 MCP Server

```bash
./gradlew :mcp-server:installDist
mcp-server/build/install/mcp-server/bin/mcp-server
```

它从 stdin 读、往 stdout 写 MCP JSON-RPC 消息，可以直接配到 MCP Inspector 或支持 stdio 的 MCP 客户端里。Windows 下用 `mcp-server.bat`。

## 三条演示流程

| 输入 | 工具链（全部经 MCP 调用） | 看点 |
|---|---|---|
| 明早送孩子上学，然后去机场 | `car_status` → `get_weather` → `calendar_create` | 多步规划 + 写操作审批 |
| 我有点冷 | `car_status` → `climate_set` | 可逆操作直接执行 |
| 把车窗打开透透气 | `car_status` → `window_control` | 安全关键操作：先审批，再被车速策略拦截 |

审批弹层会显示工具名、风险等级和完整参数；拒绝后 Agent 会明确说“没有创建/没有执行”，不会假装成功。

## A2UI 渲染演示

聊天页右上角点 **A2UI** 进入。页面上的空调面板由内置 JSONL 逐条渲染，不是写死的 Compose 布局：

```text
createSurface → updateComponents ×2 → updateDataModel
用户拖动滑杆 / 勾选 → action → 模拟 Agent → updateDataModel
```

可以看到流式渲染、数据双向绑定、动作 context 解析和模拟 Agent 回传。实现是 **v0.9.1 协议子集**：四类消息、Text/Row/Column/List/Card/Button/CheckBox/TextField/Slider/Divider，未知组件降级为占位。

![A2UI 空调面板演示](docs/images/a2ui-demo.png)

细节见 `docs/a2ui-demo.md`。

## 架构

```text
Compose UI (ChatScreen)
  │  UiItem / ChatUiState / StateFlow
  ▼
ChatViewModel ── ApprovalGate（把挂起的审批暴露给弹窗）
  │
  ▼
McpAgentRuntime
  ├── McpClient ── JSON-RPC over stdio ──► McpServer（进程内）
  │                                           └── ToolRegistry → 5 个工具
  └── AgentLoop (:agent-core)
        ├── LlmClient        MockLlmClient
        ├── ToolRegistry     McpToolAdapter × N
        ├── ApprovalGate     按客户端风险策略暂停
        └── ContextManager   裁剪发给模型的历史
  ▼
AgentSession                 完整会话历史（跨轮次复用）
```

模块职责：

- `agent-core`：Agent Loop、消息模型、工具抽象、审批与上下文。可单测、可移植。
- `mcp-core`：只关心协议，不关心具体工具。
- `mcp-server`：把一组 `Tool` 暴露成 MCP Server。
- `app`：UI + 进程内 MCP 组装。

## MCP 工具层

一次完整的工具调用流程：

```text
initialize
  → notifications/initialized
  → tools/list
  → tools/call
```

`tools/call` 请求与响应示例：

```json
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"car_status","arguments":{}}}
```

```json
{"jsonrpc":"2.0","id":3,"result":{"content":[{"type":"text","text":"{\"speed_kmh\":42,...}"}],"isError":false}}
```

关键设计：

1. **工具发现**：客户端不认识任何具体工具，启动时通过 `tools/list` 拿到名称、描述、JSON Schema 和 annotations。
2. **风险策略在客户端**：`McpRiskPolicy` 对已知工具用本地白名单，未知工具默认按 `IRREVERSIBLE` 处理。服务端 annotations 和 `_meta.risk` 只是提示，不能作为审批依据。
3. **协议与执行分离**：`McpToolAdapter` 把远程工具包装成本地 `Tool`，`AgentLoop` 完全不知道 MCP 的存在。
4. **独立演示**：App 为了不依赖外部进程，在进程内启动 `McpServer`，用双向管道模拟 stdio。换成远程 Streamable HTTP 时，只需要新增一个 `McpTransport` 实现。
5. **失败是数据**：MCP 工具错误通过 `isError` 返回，AgentLoop 转成错误 `ToolResult`，Agent 必须解释，不能假装成功。

## 关键设计

- 风险不只写在提示词里：`ToolSpec.risk` 由 harness 统一判断，`IRREVERSIBLE` / `SAFETY_CRITICAL` 自动进入审批。
- 审批不是唯一防线：`window_control` 即使被批准，执行时仍会检查车速，行驶中直接拒绝。
- Mock 与真实模型同接口：`MockLlmClient` 和未来的真实适配器都实现 `LlmClient.stream(...)`，UI 与 Loop 不改。
- 上下文可控：`ContextManager` 做保守裁剪，避免从孤立的 tool 消息开头。

## 真实模型接入（下一步）

1. 实现 `LlmClient` 的 SSE 适配器（OpenAI 兼容或 Anthropic Messages）。
2. 在设置页填 API Key，用 Android Keystore 加密后存 DataStore，**不要写进代码或仓库**。
3. 把 `McpAgentRuntime` 里的 `MockLlmClient` 换成真实客户端，保留 mock 作为录屏兜底。

## 目录

```text
cockpit-agent/
├── agent-core/                          # 纯 Kotlin Agent 运行时
│   └── src/main/kotlin/com/leo/agent/core/
│       ├── model/                       # ChatMessage / ToolSpec / LlmClient / RiskLevel
│       ├── tool/                        # Tool / ToolRegistry / CarTools
│       ├── loop/                        # AgentLoop / AgentSession / ApprovalGate / ContextManager
│       ├── mock/                        # MockLlmClient
│       └── demo/                        # Prompts / DemoAgent（本地工具版，测试用）
├── mcp-core/                            # MCP 协议实现
│   └── src/main/kotlin/com/leo/mcp/
│       ├── McpClient.kt                 # 握手、tools/list、tools/call
│       ├── McpServer.kt                 # JSON-RPC 服务端
│       ├── StdioMcpTransport.kt         # stdio 传输
│       └── McpToolAdapter.kt            # 远程工具 → 本地 Tool + 风险策略
├── mcp-server/                          # 独立 stdio MCP Server
├── a2ui-core/                           # A2UI v0.9.1 协议子集
│   └── src/main/kotlin/com/leo/a2ui/
│       ├── A2uiParser.kt                # JSONL → 强类型消息
│       ├── A2uiSurface.kt               # 组件表 + 数据模型状态
│       ├── A2uiDataModel.kt             # 路径绑定 / formatString
│       └── A2uiActions.kt               # action context 构造
├── app/                                 # Compose UI
│   └── src/main/
│       ├── assets/a2ui/climate_demo.jsonl   # 内置演示脚本
│       └── java/com/leo/cockpitagent/
│           ├── MainActivity.kt
│           ├── agent/McpAgentRuntime.kt     # 进程内 MCP 组装
│           ├── a2ui/                        # 渲染器 / 演示页 / ViewModel
│           └── ui/                          # ChatScreen / ChatViewModel / UiModels / theme
└── docs/                                # 需求、规格、A2UI 说明、排期
```

## 文档

- 需求文档（需求入口、优先级、状态、变更记录）：`docs/requirements.md`
- 详细规格（页面、工具 schema、风险策略、10 个评测场景）：`docs/agent-app-spec.md`
- A2UI 演示说明（协议子集、代码结构、安全降级）：`docs/a2ui-demo.md`
- 四周排期与 8 周计划映射：`docs/agent-app-4week-plan.md`

## Roadmap

- [x] MCP 工具协议（客户端 + 服务端 + 独立 Server）
- [x] A2UI v0.9.1 协议子集与渲染演示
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
- App 目前用进程内 MCP Server 桥接，尚未接远程 HTTP MCP Server。
- A2UI 只实现 v0.9.1 子集，未接官方 SDK/完整 catalog，也没有 JSON Schema 校验。
- 没有无障碍自动化、没有多 Agent。
