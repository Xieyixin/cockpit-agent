# A2UI 渲染演示（v0.9.1 子集）

> 对应需求：FR-27、FR-28
> 配套学习笔记：`G:\work\notes\a2ui-入门.md`
> 协议官网：<https://a2ui.org/> · 仓库：<https://github.com/a2ui-project/a2ui>

## 1. 这个演示证明什么

聊天页右上角点 **A2UI** 进入演示页。页面上的空调面板**不是写死的 Compose 布局**，而是客户端逐条接收 A2UI JSONL 消息后，用原生 Compose 组件渲染出来的：

```text
Agent / Mock 脚本
  ├─ createSurface       建一个 surface
  ├─ updateComponents    发扁平组件表（可多次、可乱序，按 id 引用）
  ├─ updateDataModel     发数据（组件通过路径绑定）
  └─ 用户交互
        ├─ functionCall ──► 本地函数白名单 ──► MockVehicleManager
        │                    （不经过 Agent，模型离线也能用）
        └─ event ─────────► Agent（仅开放式动作）
                              └─ updateDataModel（回传结果，界面自动刷新）
```

演示里可以观察到四件事：

1. **流式渲染**：消息一条条到达，界面从半成品逐步补全。
2. **双向绑定**：拖动温度滑杆、勾选座椅加热，会立刻写进本地数据模型。
3. **本地动作**：点「应用」生成 `functionCall`，args 已从数据模型解析，由 host 白名单直接执行。
4. **落到车控**：温度调用 `MockVehicleManager.setClimateTemperature`，座椅加热调用 `MockVehicleManager.setHeating`；页面下方的「模拟车控状态」立刻更新，**不经过大模型**。
5. **离线可用**：模型或网络不可用时，已渲染的页面和本地车控照常工作；只有 `event` 类开放式动作才依赖 Agent。

![A2UI 空调面板演示](images/a2ui-demo.png)

## 2. 入口与操作

1. 启动 App，进入聊天页。
2. 点右上角 **A2UI**。
3. 等 4 条消息播放完（约 1 秒），面板出现。
4. 调温度 / 勾选座椅加热 → 点「应用」：
   - 「动作日志」区域出现一条带「本地动作」前缀的 functionCall JSON。
   - 「模拟车控状态」立刻变成刚才设定的温度与座椅加热开关。
   - 底部状态文案立刻变成“已下发模拟车控：目标 24°C …”。
   - 「协议消息」仍为 4 条：本地动作不产生 Agent 消息。
5. 页面最后一张「本地函数目录」卡片，是接入真实 Agent 时要注入提示词的契约。
6. 点右上角刷新图标可重播；返回箭头回到聊天页。

也可以在命令行直接进入演示页（方便截图/调试）：

```bash
adb shell am start -n com.leo.cockpitagent/.MainActivity --ez a2ui true
```

## 3. 代码结构

| 文件 | 职责 |
|---|---|
| `a2ui-core/.../A2uiModels.kt` | 四类消息、组件、action 的数据模型 |
| `a2ui-core/.../A2uiParser.kt` | JSONL → 强类型消息，校验 envelope 只能有一种类型 |
| `a2ui-core/.../JsonPointers.kt` | RFC 6901 读取/写入、scope + 相对路径拼接 |
| `a2ui-core/.../A2uiDataModel.kt` | Dynamic* 解析、`formatString`、少量布尔函数 |
| `a2ui-core/.../A2uiSurface.kt` | 组件表 + 数据模型的不可变状态，应用单条消息 |
| `a2ui-core/.../A2uiActions.kt` | 从 Button 的 action.event 构造 action，解析 context |
| `app/.../a2ui/A2uiRenderer.kt` | Compose 递归渲染、组件白名单、深度/数量保护 |
| `app/.../a2ui/A2uiDemoViewModel.kt` | 读 assets 脚本、流式播放、本地动作白名单、可选模拟 Agent 回传 |
| `app/.../a2ui/A2uiDemoScreen.kt` | 演示页：渲染结果、模拟车控状态、动作日志、协议日志、函数目录 |
| `app/.../a2ui/LocalFunctionCatalog.kt` | 本地函数声明（名称、说明、参数 Schema）及提示词序列化 |
| `app/.../manager/MockVehicleManager.kt` | 模拟车辆：保存空调目标温度与座椅加热状态，替代真实 VHAL |
| `app/src/main/assets/a2ui/climate_demo.jsonl` | 内置 4 条消息 |

## 4. 支持的协议子集

### 4.1 消息

| 消息 | 支持 | 说明 |
|---|---|---|
| `createSurface` | ✅ | 记录 `surfaceId`、`catalogId`、`theme`、`sendDataModel` |
| `updateComponents` | ✅ | 按 id 合并进组件表；允许引用尚未到达的子组件 |
| `updateDataModel` | ✅ | 按 JSON Pointer upsert/删除；`/` 替换整个模型 |
| `deleteSurface` | ✅ | ViewModel 清空当前表面 |
| 1.0 的 `callRendererFunction` 等 | ❌ | 演示按 0.9.1 实现 |

### 4.2 组件

| 组件 | 支持 | 备注 |
|---|---|---|
| `Text` | ✅ | 字面量 / `path` / `formatString`；variant 映射 Material 字体 |
| `Row` / `Column` | ✅ | 支持 `children` 数组、`weight`、简单对齐 |
| `List` | ✅ | 支持 `children` 模板（`path` + `componentId`） |
| `Card` | ✅ | `child` 单子节点 |
| `Button` | ✅ | `child` 或 `text`；primary / borderless；action.event |
| `CheckBox` | ✅ | 双向绑定 |
| `TextField` | ✅ | 双向绑定 |
| `Slider` | ✅ | 双向绑定，支持 min/max/step |
| `Divider` | ✅ | 横向 / 纵向 |
| `Image` / `Icon` / `Video` / `AudioPlayer` / `Tabs` / `Modal` / `DateTimeInput` / `ChoicePicker` | ❌ | 未知类型显示错误色占位，不崩溃 |

### 4.3 数据绑定与函数

- 动态值三种形态：字面量、`{"path": "/a/b"}`、`{"call": "formatString", "args": {...}}`。
- 相对路径：列表模板里 `name` 会解析成 `/items/0/name`。
- 已实现函数：`formatString`、`required`、`and`、`or`、`not`。
- 未实现函数返回空值，不执行任何代码。

### 4.4 动作

- `action.functionCall`：本地动作，先查 host 预注册的白名单，命中才执行；未注册的函数直接忽略，不执行任何代码。
- `action.event`：服务端动作，解析 `context` 后交给 `onAction`，由调用方决定是否发给 Agent。
- `functionCall.args` 中的 `{path}` 在点击时解析成当前值。
- 演示里的「应用」「取消」都走 `functionCall`，因此大模型离线时车控仍然可用。

### 4.5 本地函数目录（给 Agent 的契约）

`app/.../a2ui/LocalFunctionCatalog.kt` 用 `LocalFunctionSpec` 声明本地可用函数：名称、用途说明、参数 JSON Schema。

```json
[
  {
    "name": "applyClimate",
    "description": "应用空调目标温度与座椅加热状态；温度越界会被夹到 16-30°C。",
    "parameters": {
      "type": "object",
      "properties": {
        "temperature": {"type": "integer", "minimum": 16, "maximum": 30},
        "seatHeating": {"type": "boolean"}
      },
      "required": ["temperature", "seatHeating"]
    }
  },
  {
    "name": "dismiss",
    "description": "取消本次空调设置，不提交任何参数。",
    "parameters": {"type": "object", "properties": {}}
  }
]
```

- 生成 UI 前，把 `LocalFunctionCatalog.toPromptJson()` 和组件 catalog 一起注入 Agent 提示词，模型才知道可以写哪些 `functionCall`。
- 点击时仍按 `localFunctions` 白名单查表执行；**目录只影响模型命中率，白名单才负责安全**。
- `A2uiDemoViewModel` 启动时校验目录名称与实现表一一对应，防止“告诉了模型但本地没实现”；新增本地函数必须同时改两处。
- 演示页最后的「本地函数目录」卡片展示的就是这份契约。

## 5. 内置脚本逐条说明

`app/src/main/assets/a2ui/climate_demo.jsonl`：

1. **createSurface**：`surfaceId=climate_panel`，catalog 指向官方 v0.9.1 basic catalog。
2. **updateComponents**：先发 `root → Card → Column → 标题/说明/分割线/状态文案`。
3. **updateComponents**：再发滑杆、复选框、两个按钮、结果文案；按钮分别绑定 `applyClimate`、`dismiss` 本地动作。
4. **updateDataModel**：写入 `/climate`，包含目标温度、座椅加热、状态文案。

> 顺序刻意打散，用来验证“组件可以先到、数据可以后到、子组件可以晚到”的渐进渲染能力。

## 6. 安全与降级设计

这是**演示级渲染器**，但刻意保留了几个正确方向：

1. **声明式、无代码**：只解析 JSON，不执行 Agent 传来的任何脚本或表达式；函数是白名单实现。
2. **组件白名单**：`when (component.type)` 只渲染已知类型，未知类型降级为占位。
3. **引用保护**：渲染路径用 `ancestors` 检测环，`MAX_DEPTH=24` 限制深度，`MAX_CHILDREN=64` 限制单容器子节点数。
4. **本地动作白名单**：只执行 host 预注册的 `functionCall`，未知函数忽略；确定性车控不把大模型放在关键路径上。
4. **数据模型不越权**：`onDataChange` 只写本地 JSON，不触发网络或车控；真正的副作用必须走 action → Agent → 风险审批。
5. **文案与输入分离**：输入组件写模型后，其他绑定同一路径的 Text 自动刷新，不需要 Agent 往返。

**没做的**（生产环境需要补）：

- JSON Schema 校验与 `VALIDATION_FAILED` 回传。
- catalogId 白名单校验（当前只记录，不拒绝未知 catalog）。
- `sendDataModel` 随动作回传；当前 action 只带 context 里显式声明的字段。
- 函数参数校验、`allowedCallers` / `requiresUserActivation`（这些是 1.0 概念）。
- 大规模组件树的性能优化与无障碍属性。

## 7. 为什么用 v0.9.1，而不是 1.0

- 1.0 于 **2026-11-11** 发布，是稳定版；但截至本文档编写时，**Android Jetpack Compose 官方渲染器仍以 0.9.1 为主**（官方发布说明标注 1.0 “coming soon”）。
- 本 demo 的目标是理解协议骨架，0.9.1 与 1.0 的核心概念（surface、catalog、邻接表、数据模型、action）一致。
- 如果迁移到 1.0，主要改动：
  - 绑定键 `path`/`call` → `@path`/`@call`。
  - `createSurface` 可直接携带 `components` 和 `dataModel`（单消息建面）。
  - `theme` 字段被移除，视觉完全交给客户端主题。
  - 新增 `callRendererFunction` / `callAgentFunction` / `rendererFunctionResponse` / `agentFunctionResponse` 双向函数调用。
  - `updateDataModel` 的 `value` 变为必填，删除要显式传 `null`。
  - 术语 client/server → renderer/agent，MIME 为 `application/a2ui+json`。

## 8. 怎么换成自己的脚本

1. 改 `app/src/main/assets/a2ui/climate_demo.jsonl`，保持一行一条 JSON。
2. 确保有且只有一个 `id=root` 的组件。
3. 子组件 id 必须能在同一 surface 的组件表里找到；否则该节点不渲染（渐进渲染允许暂时缺失）。
4. 数据绑定用 `/absolute/path` 或列表作用域内的相对路径。
5. 重新 `./gradlew :app:assembleDebug` 安装即可。

也可以把脚本改成由真实模型/Agent 流式产生：ViewModel 里把 `loadScript()` 换成 SSE/WebSocket 的 `Flow<String>`，每收到一行就 `A2uiParser.parseLine` 后 `apply`，并保留当前 UI。

## 9. 验收

- `./gradlew :a2ui-core:test` 全绿（7 个用例）。
- `./gradlew :app:assembleDebug` 通过。
- 真机验证（2026-12-10）：4 条消息播放完出现面板；拖到 26°C、勾选座椅加热后点「应用」，action 中 `temperature=26`、`seatHeating=true`，模拟回传后状态变为“已应用：目标 26°C，座椅加热开启”。

## 10. 真实大模型模式（DeepSeek）

- 演示页顶部「模型来源」可切换 **Mock 模式**（默认，播放内置 `climate_demo.jsonl`，即原演示流程）与 **真实大模型**。
- 选择真实大模型后填入 DeepSeek API Key（`sk-...`），点「调用 DeepSeek 生成卡片」或键盘 Done 即可；Key 与模式保存在本机 SharedPreferences（`a2ui_llm_settings`），不上传、不写日志。
- 真实模式每次生成都会读取 `MockVehicleManager.getWeatherInfo()` 与 `MockVehicleManager.getClimateState()`（目标温度、座椅加热），由 `A2uiPromptBuilder` 组装系统/用户提示词：
  - 系统提示词约定 A2UI v0.9.1 JSONL 格式、可用组件目录（Text/Row/Column/Card/Slider/CheckBox/Button/Divider 等）、本地函数目录 `applyClimate`/`dismiss` 与固定数据路径；
  - 要求模型输出「上半部分天气 → 中间是否开空调/座椅加热的建议 → 下半部分温度滑杆、座椅加热复选框、应用/取消按钮」的一张卡片。
- `DeepSeekClient` 用 `HttpURLConnection` 直连 `https://api.deepseek.com/chat/completions`（`stream=true`），解析 SSE 的 `choices[0].delta.content`；`A2uiDemoViewModel` 按行切分并逐条解析应用，兼容代码块标记与跨行 JSON，原文展示在「大模型原始输出」卡片。
- 「应用」仍是本地 `functionCall`，直接写 `MockVehicleManager`，不依赖大模型；模型或网络失败时只提示错误，不影响车控。
- 新增/修改文件：`LlmSettings.kt`、`DeepSeekClient.kt`、`A2uiPromptBuilder.kt`、`A2uiDemoViewModel.kt`、`A2uiDemoScreen.kt`、`MainActivity.kt`、`MockVehicleManager.kt`。

### 10.1 车辆状态一致性修复（2026-12-23）

- 提示词要求初始数据模型的 `climate.targetTemperature` / `climate.seatHeating` **原样使用当前车辆值**，推荐值只写在中间建议里，避免重新生成时卡片显示模型推荐值而不是刚调好的温度。
- 模型输出的 `applyClimate` 按钮 args 在客户端强制规范化为路径绑定（`{"path":"/climate/targetTemperature"}`、`{"path":"/climate/seatHeating"}`），防止模型写死字面量导致拖动滑杆后再点「应用」仍下发旧值。
- 真实模式新增「本次传给 DeepSeek 的车辆上下文」卡片，可直接核对模型读到的温度与座椅加热状态。
