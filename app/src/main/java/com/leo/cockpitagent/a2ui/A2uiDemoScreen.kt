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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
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
    /** 重播内置 JSONL 脚本。 */
    onReplay: () -> Unit,
    /** 服务端动作回调。 */
    onAction: (A2uiAction) -> Unit,
    /** 输入组件写回数据模型的回调。 */
    onDataChange: (String, JsonElement) -> Unit,
    /** 本地动作白名单。 */
    localFunctions: Map<String, (A2uiFunctionCall) -> Unit>,
    /** 可注入 Agent 提示词的本地函数目录。 */
    functionCatalog: List<LocalFunctionSpec>,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("A2UI 渲染演示", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "协议 v0.9.1 · 声明式 JSON → Compose 原生组件",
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
            item(key = "intro") { IntroCard() }

            item(key = "surface") {
                when {
                    state.error != null -> MessageCard(
                        title = "渲染失败",
                        message = state.error,
                        isError = true,
                    )

                    state.surface != null -> A2uiSurfaceView(
                        surface = state.surface,
                        onAction = onAction,
                        onDataChange = onDataChange,
                        localFunctions = localFunctions,
                    )

                    state.streaming -> MessageCard(
                        title = "正在接收协议流…",
                        message = "createSurface → updateComponents → updateDataModel",
                    )

                    else -> MessageCard(
                        title = "surface 已删除",
                        message = "Agent 发送 deleteSurface 后，整块界面已被移除。",
                    )
                }
            }

            item(key = "vehicle") { MockVehicleCard(state.mockClimate) }
            item(key = "actions") { ActionLogCard(state.actionLog) }
            item(key = "protocol") { ProtocolCard(state.messages) }
            item(key = "catalog") { LocalFunctionCatalogCard(functionCatalog) }
        }
    }
}

/** 顶部说明卡:告诉用户这块界面不是写死的。 */
@Composable
private fun IntroCard() {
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
                "下面的空调面板由 Agent 以 JSON 描述，客户端按预批准组件目录渲染。" +
                    "拖动滑杆或勾选座椅加热，再点「应用」，温度与座椅加热会由本地动作直接写入 MockVehicleManager，不经过大模型。",
                style = MaterialTheme.typography.bodySmall,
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
