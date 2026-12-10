package com.leo.cockpitagent.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.leo.agent.core.loop.ApprovalRequest
import com.leo.agent.core.model.RiskLevel

/** 聊天主界面:消息流、输入栏和审批弹窗。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    onReset: () -> Unit,
    onOpenA2ui: () -> Unit,
) {
    // 消息列表滚动状态。
    val listState = rememberLazyListState()

    // 最后一条助手消息的长度,用于流式输出时持续滚动到底部。
    val lastAssistantLength = (state.items.lastOrNull() as? UiItem.Assistant)?.text?.length ?: 0

    // 新消息或流式文本增长时自动滚到底部。
    LaunchedEffect(state.items.size, lastAssistantLength) {
        if (state.items.isNotEmpty()) {
            listState.animateScrollToItem(state.items.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CoPilot", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "座舱 Agent 验证端",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    // 运行中显示一个小进度圈。
                    if (state.running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                    }

                    // MCP 工具层连接状态。
                    McpBadge(state.mcp)
                    TextButton(onClick = onOpenA2ui) {
                        Text("A2UI", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = onReset) {
                        Icon(Icons.Default.Refresh, contentDescription = "重置会话")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            InputBar(
                state = state,
                onInputChange = onInputChange,
                onSend = onSend,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 没有消息时展示欢迎卡片和建议问句。
            if (state.items.isEmpty()) {
                item(key = "welcome") {
                    WelcomeCard(
                        enabled = state.mcp is McpStatus.Connected,
                        onSuggestion = { suggestion ->
                            onInputChange(suggestion)
                            onSend()
                        },
                    )
                }
            }

            // 按类型渲染消息、助手回复和工具卡片。
            items(items = state.items, key = { it.id }) { item ->
                when (item) {
                    is UiItem.User -> UserBubble(item)
                    is UiItem.Assistant -> AssistantBubble(item)
                    is UiItem.Tool -> ToolCard(item)
                }
            }

            // 错误信息固定放在列表末尾。
            state.error?.let { message ->
                item(key = "error") { ErrorCard(message) }
            }
        }
    }

    // 有审批请求时覆盖显示确认弹窗。
    state.approval?.let { request ->
        ApprovalDialog(
            request = request,
            onApprove = onApprove,
            onDeny = onDeny,
        )
    }
}

/** 空会话时的欢迎卡片和快捷指令。 */
@Composable
private fun WelcomeCard(
    enabled: Boolean,
    onSuggestion: (String) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("你好，我是 CoPilot", style = MaterialTheme.typography.titleMedium)
            Text(
                "这是座舱 Agent 的手机验证端：自己实现的 Agent Loop + MCP 工具协议 + 风险审批。模型使用确定性 Mock，工具通过 MCP 发现和调用，不花 API 费用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text("试试这些指令", style = MaterialTheme.typography.labelMedium)

            listOf(
                "明早送孩子上学，然后去机场",
                "我有点冷",
                "把车窗打开透透气",
            ).forEach { suggestion ->
                OutlinedButton(
                    onClick = { onSuggestion(suggestion) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        suggestion,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 右对齐的用户消息气泡。 */
@Composable
private fun UserBubble(item: UiItem.User) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                text = item.text,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** 左对齐的助手消息气泡,流式输出时带光标。 */
@Composable
private fun AssistantBubble(item: UiItem.Assistant) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "AI",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                text = item.text + if (item.streaming) " ▍" else "",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** 工具调用卡片,展示名称、风险、状态和参数,可展开结果。 */
@Composable
private fun ToolCard(item: UiItem.Tool) {
    // 是否展开查看完整参数和执行结果。
    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }

    // 不同执行状态用不同颜色。
    val statusColor = when (item.status) {
        ToolStatus.AWAITING -> MaterialTheme.colorScheme.tertiary
        ToolStatus.RUNNING -> MaterialTheme.colorScheme.secondary
        ToolStatus.DONE -> MaterialTheme.colorScheme.primary
        ToolStatus.DENIED -> MaterialTheme.colorScheme.onSurfaceVariant
        ToolStatus.FAILED -> MaterialTheme.colorScheme.error
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        item.status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
                RiskBadge(item.risk)
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        if (expanded) "收起" else "详情",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            // 参数 JSON,折叠时最多两行。
            Text(
                text = item.arguments,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )

            // 展开后显示完整执行结果。
            AnimatedVisibility(visible = expanded && item.result != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    )
                    Text(
                        "执行结果",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = item.result.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

/** MCP 工具层状态徽标。 */
@Composable
private fun McpBadge(status: McpStatus) {
    val (text, color) = when (status) {
        McpStatus.Connecting -> "MCP …" to MaterialTheme.colorScheme.tertiary
        is McpStatus.Connected -> "MCP ${status.toolCount}" to MaterialTheme.colorScheme.secondary
        is McpStatus.Failed -> "MCP 失败" to MaterialTheme.colorScheme.error
    }

    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

/** 风险等级小标签。 */
@Composable
private fun RiskBadge(risk: RiskLevel) {
    // 安全关键用错误色,其余用强调色。
    val color = when (risk) {
        RiskLevel.READ -> MaterialTheme.colorScheme.secondary
        RiskLevel.REVERSIBLE -> MaterialTheme.colorScheme.tertiary
        RiskLevel.IRREVERSIBLE -> MaterialTheme.colorScheme.tertiary
        RiskLevel.SAFETY_CRITICAL -> MaterialTheme.colorScheme.error
    }

    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            risk.label(),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

/** 错误提示卡片。 */
@Composable
private fun ErrorCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** 高风险工具执行前的确认弹窗。 */
@Composable
private fun ApprovalDialog(
    request: ApprovalRequest,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDeny,
        icon = {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = { Text("需要你确认") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Agent 准备调用工具 ${request.spec.name}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "风险等级：${request.spec.risk.label()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                // 展示完整参数,让用户知道将发生什么。
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = request.call.arguments.toString(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Text(
                    "确认后才会真正执行；拒绝不会产生副作用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onApprove) { Text("允许执行") }
        },
        dismissButton = {
            TextButton(onClick = onDeny) { Text("拒绝") }
        },
    )
}

/** 底部输入栏。 */
@Composable
private fun InputBar(
    state: ChatUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    // MCP 已连接、没有任务在跑、输入非空时才允许发送。
    val canSend = !state.running && state.input.isNotBlank() && state.mcp is McpStatus.Connected

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = state.input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (state.mcp is McpStatus.Connecting) {
                            "MCP 连接中…"
                        } else {
                            "说说你想让车做什么…"
                        },
                    )
                },
                enabled = !state.running,
                maxLines = 3,
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送")
            }
        }
    }
}
