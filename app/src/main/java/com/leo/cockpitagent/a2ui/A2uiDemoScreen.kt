package com.leo.cockpitagent.a2ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.leo.a2ui.A2uiAction
import com.leo.a2ui.A2uiFunctionCall
import com.leo.cockpitagent.manager.MockClimateState
import kotlinx.serialization.json.JsonElement

/** A2UI 渲染演示页:左边看渲染结果,右边看协议消息和动作回传。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun A2uiDemoScreen(
    /** 页面状态。 */
    state: A2uiDemoUiState,
    /** 返回聊天页。 */
    onBack: () -> Unit,
    /** 按当前模式重新生成(Mock 重播脚本 / 真实模式重新请求大模型)。 */
    onReplay: () -> Unit,
    /** 服务端动作回调。 */
    onAction: (A2uiAction) -> Unit,
    /** 输入组件写回数据模型的回调。 */
    onDataChange: (String, JsonElement) -> Unit,
    /** 本地动作白名单。 */
    localFunctions: Map<String, (A2uiFunctionCall) -> Unit>,
    /** 可注入 Agent 提示词的本地函数目录。 */
    functionCatalog: List<LocalFunctionSpec>,
    /** 切换 Mock / 真实大模型模式。 */
    onToggleMock: (Boolean) -> Unit = {},
    /** 更新 DeepSeek API Key。 */
    onApiKeyChange: (String) -> Unit = {},
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("A2UI 生成演示", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (state.useMock) {
                                "Mock 模式 · 内置 JSONL 脚本"
                            } else {
                                "真实大模型 · DeepSeek 实时生成"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    // 流式接收期间显示小进度圈。
                    if (state.streaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    IconButton(onClick = onReplay) {
                        Icon(Icons.Default.Refresh, contentDescription = "重播")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "config") {
                ModelConfigCard(
                    state = state,
                    onToggleMock = onToggleMock,
                    onApiKeyChange = onApiKeyChange,
                    onRegenerate = onReplay,
                )
            }
            item(key = "intro") { IntroCard(useMock = state.useMock) }

            if (state.error != null) {
                item(key = "error") {
                    MessageCard(
                        title = "生成或渲染失败",
                        message = state.error,
                        isError = true,
                    )
                }
            }

            item(key = "surface") {
                when {
                    state.surface != null -> A2uiSurfaceView(
                        surface = state.surface,
                        onAction = onAction,
                        onDataChange = onDataChange,
                        localFunctions = localFunctions,
                    )

                    state.streaming && state.useMock -> MessageCard(
                        title = "正在接收协议流…",
                        message = "createSurface → updateComponents → updateDataModel",
                    )

                    state.streaming -> MessageCard(
                        title = "正在等待大模型生成卡片…",
                        message = "DeepSeek 正在根据天气与车辆空调信息输出 A2UI JSONL",
                    )

                    state.error == null -> MessageCard(
                        title = "surface 已删除",
                        message = "Agent 发送 deleteSurface 后，整块界面已被移除。",
                    )
                }
            }

            if (!state.useMock && state.requestSnapshot.isNotBlank()) {
                item(key = "snapshot") { RequestSnapshotCard(state.requestSnapshot) }
            }
            if (!state.useMock && state.rawOutput.isNotBlank()) {
                item(key = "raw") { RawOutputCard(state.rawOutput) }
            }
            item(key = "vehicle") { MockVehicleCard(state.mockClimate) }
            item(key = "actions") { ActionLogCard(state.actionLog) }
            item(key = "protocol") { ProtocolCard(state.messages) }
            item(key = "catalog") { LocalFunctionCatalogCard(functionCatalog) }
        }
    }
}

/** 模型模式配置卡:切换 Mock / 真实大模型,填写 DeepSeek API Key。 */
@Composable
private fun ModelConfigCard(
    state: A2uiDemoUiState,
    onToggleMock: (Boolean) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onRegenerate: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("模型来源", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.useMock,
                    onClick = { onToggleMock(true) },
                    enabled = !state.streaming,
                    label = { Text("Mock 模式") },
                )
                FilterChip(
                    selected = !state.useMock,
                    onClick = { onToggleMock(false) },
                    enabled = !state.streaming,
                    label = { Text("真实大模型") },
                )
            }
            Text(
                if (state.useMock) {
                    "Mock 模式：播放内置 A2UI 脚本，就是当前的演示流程，不消耗任何额度。"
                } else {
                    "真实模式：读取 MockVehicleManager 的天气与空调状态，调用 DeepSeek " +
                        "${LlmSettings.DEFAULT_MODEL} 现场生成 A2UI JSONL。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!state.useMock) {
                OutlinedTextField(
                    value = state.apiKey,
                    onValueChange = onApiKeyChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("DeepSeek API Key") },
                    placeholder = { Text("sk-...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!state.streaming) onRegenerate() },
                    ),
                )
                Text(
                    "Key 只保存在本机 SharedPreferences，不上传、不写日志。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onRegenerate,
                enabled = !state.streaming,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        state.streaming -> "生成中…"
                        state.useMock -> "重播 Mock 脚本"
                        else -> "调用 DeepSeek 生成卡片"
                    },
                )
            }
        }
    }
}

/** 顶部说明卡:告诉用户这块界面不是写死的。 */
@Composable
private fun IntroCard(useMock: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("这不是写死的 Compose 页面", style = MaterialTheme.typography.titleSmall)
            Text(
                if (useMock) {
                    "下面的空调面板由 Agent 以 JSON 描述，客户端按预批准组件目录渲染。" +
                        "拖动滑杆或勾选座椅加热，再点「应用」，温度与座椅加热会由本地动作直接写入 MockVehicleManager，不经过大模型。"
                } else {
                    "这张卡片由 DeepSeek 根据当前天气和车辆空调状态现场生成 A2UI JSONL，" +
                        "客户端一边流式接收一边渲染。上半部分天气、中间开空调建议、下半部分温度与座椅加热控制全部来自模型输出；" +
                        "拖动滑杆后需点「应用」才会写入 MockVehicleManager，再点「调用 DeepSeek 生成卡片」时模型读到的就是已应用的新值。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 展示最近一次发给 DeepSeek 的车辆上下文快照,用来核对模型读到的温度与座椅加热状态。 */
@Composable
private fun RequestSnapshotCard(snapshot: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("本次传给 DeepSeek 的车辆上下文（MockVehicleManager）", style = MaterialTheme.typography.titleSmall)
            Text(
                text = snapshot,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

/** 展示大模型返回的原始文本,便于演示协议内容和排查格式问题。 */
@Composable
private fun RawOutputCard(raw: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("大模型原始输出（DeepSeek → A2UI JSONL）", style = MaterialTheme.typography.titleSmall)
            Text(
                text = raw,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 通用消息卡。 */
@Composable
private fun MessageCard(
    title: String,
    message: String,
    isError: Boolean = false,
) {
    val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = color)
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 展示模拟车辆实际收到的空调与座椅加热状态。 */
@Composable
private fun MockVehicleCard(climate: MockClimateState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("模拟车控状态（MockVehicleManager）", style = MaterialTheme.typography.titleSmall)
            Text(
                "空调目标温度：${climate.targetTemperature}°C",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "座椅加热：${if (climate.seatHeating) "开启" else "关闭"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 动作日志:展示本地执行记录和回传 Agent 的 action。 */
@Composable
private fun ActionLogCard(log: List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("动作日志（本地执行 / 回传 Agent）", style = MaterialTheme.typography.titleSmall)
            if (log.isEmpty()) {
                Text(
                    "还没有动作。拖动滑杆、勾选座椅加热后点「应用」试试。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                log.takeLast(3).forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

/** 展示可注入 Agent 提示词的本地函数目录,强调它与执行白名单同源。 */
@Composable
private fun LocalFunctionCatalogCard(specs: List<LocalFunctionSpec>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("本地函数目录（注入 Agent 的契约）", style = MaterialTheme.typography.titleSmall)
            Text(
                "模型只能使用这里声明的函数名；本地执行仍按同名白名单查找，未声明的调用会被忽略。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            specs.forEach { spec ->
                Text(
                    spec.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    spec.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    spec.parameters.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 协议消息日志:展示 Agent 发来的原始 JSONL 和模拟回传。 */
@Composable
private fun ProtocolCard(lines: List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("协议消息（Agent → Renderer）", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${lines.size} 条",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            lines.forEachIndexed { index, line ->
                Text(
                    text = "${index + 1}. $line",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
