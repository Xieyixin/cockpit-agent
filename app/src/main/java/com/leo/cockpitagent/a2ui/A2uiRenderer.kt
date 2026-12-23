package com.leo.cockpitagent.a2ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.leo.a2ui.A2uiAction
import com.leo.a2ui.A2uiActions
import com.leo.a2ui.A2uiComponent
import com.leo.a2ui.A2uiFunctionCall
import com.leo.a2ui.A2uiSurface
import com.leo.a2ui.JsonPointers
import com.leo.a2ui.asBoolean
import com.leo.a2ui.asDouble
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.roundToInt

/** 单条渲染分支的最大深度,防止恶意组件树无限递归。 */
private const val MAX_DEPTH = 24

/** 单个容器最多渲染的子节点数,防止组件树爆炸。 */
private const val MAX_CHILDREN = 64
private const val TAG = "A2uiRenderer"

/** 把 A2UI 组件树渲染成 Compose 原生组件。 */
@Composable
fun A2uiSurfaceView(
    /** 当前表面状态。 */
    surface: A2uiSurface,
    /** 服务端动作回调,由调用方转给 Agent。 */
    onAction: (A2uiAction) -> Unit,
    /** 输入组件写回数据模型的回调,参数为绝对路径和新值。 */
    onDataChange: (String, JsonElement) -> Unit,
    /** 本地动作白名单:命中则直接执行,不经过 Agent。 */
    localFunctions: Map<String, (A2uiFunctionCall) -> Unit> = emptyMap(),
    /** 外层修饰符。 */
    modifier: Modifier = Modifier,
) {
    val root = surface.root
    if (root == null) {
        Text(
            "等待 root 组件…",
            modifier = modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    A2uiNode(
        surface = surface,
        componentId = root.id,
        scope = null,
        onAction = onAction,
        onDataChange = onDataChange,
        localFunctions = localFunctions,
        ancestors = emptySet(),
        depth = 0,
        modifier = modifier,
    )
}

/** 按组件类型递归渲染一个节点。 */
@Composable
private fun A2uiNode(
    /** 表面状态。 */
    surface: A2uiSurface,
    /** 当前组件 ID。 */
    componentId: String,
    /** 当前列表作用域,根作用域为 null。 */
    scope: String?,
    /** 服务端动作回调。 */
    onAction: (A2uiAction) -> Unit,
    /** 数据回写回调。 */
    onDataChange: (String, JsonElement) -> Unit,
    /** 本地动作白名单。 */
    localFunctions: Map<String, (A2uiFunctionCall) -> Unit>,
    /** 当前渲染路径上的组件 ID,用于检测环。 */
    ancestors: Set<String>,
    /** 当前递归深度。 */
    depth: Int,
    /** 节点修饰符。 */
    modifier: Modifier = Modifier,
) {
    if (depth > MAX_DEPTH || componentId in ancestors) {
        UnsupportedChip("循环或过深的组件引用")
        return
    }
    val component = surface.components[componentId] ?: return
    val nextAncestors = ancestors + componentId

    when (component.type) {
        "Text" -> {
            // 文案支持字面量、数据路径和 formatString。
            val variant = component.string("variant")
            Text(
                text = surface.dataModel.display(component.properties["text"], scope),
                modifier = modifier,
                style = textStyle(variant),
                color = if (variant == "caption") {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    Color.Unspecified
                },
            )
        }

        "Row" -> Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = horizontalArrangement(component.string("justify")),
            verticalAlignment = verticalAlignment(component.string("align")),
        ) {
            // 行内子节点按 weight 分配宽度,其余按内容宽度排列。
            for (ref in childRefs(surface, component, scope)) {
                val weight = surface.components[ref.id]?.number("weight")?.toFloat()
                if (weight != null && weight > 0f) {
                    Box(Modifier.weight(weight)) {
                        A2uiNode(
                            surface, ref.id, ref.scope, onAction, onDataChange, localFunctions,
                            nextAncestors, depth + 1,
                        )
                    }
                } else {
                    A2uiNode(
                        surface, ref.id, ref.scope, onAction, onDataChange, localFunctions,
                        nextAncestors, depth + 1,
                    )
                }
            }
        }

        "Column" -> Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = verticalArrangement(component.string("justify")),
        ) {
            // 列内子节点同样支持 weight 抢占剩余高度。
            for (ref in childRefs(surface, component, scope)) {
                val weight = surface.components[ref.id]?.number("weight")?.toFloat()
                if (weight != null && weight > 0f) {
                    Box(Modifier.weight(weight)) {
                        A2uiNode(
                            surface, ref.id, ref.scope, onAction, onDataChange, localFunctions,
                            nextAncestors, depth + 1,
                        )
                    }
                } else {
                    A2uiNode(
                        surface, ref.id, ref.scope, onAction, onDataChange, localFunctions,
                        nextAncestors, depth + 1,
                    )
                }
            }
        }

        // List 与 Column 的差别留到接入官方 catalog 时再处理。
        "List" -> Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (ref in childRefs(surface, component, scope)) {
                A2uiNode(
                    surface, ref.id, ref.scope, onAction, onDataChange, localFunctions,
                    nextAncestors, depth + 1,
                )
            }
        }

        "Card" -> Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Box(Modifier.padding(16.dp)) {
                component.string("child")?.let { childId ->
                    A2uiNode(
                        surface = surface,
                        componentId = childId,
                        scope = scope,
                        onAction = onAction,
                        onDataChange = onDataChange,
                        localFunctions = localFunctions,
                        ancestors = nextAncestors,
                        depth = depth + 1,
                    )
                }
            }
        }

        "Button" -> {
            val onClick: () -> Unit = {
                Log.d(TAG,"component is $component dataModel is ${surface.dataModel} scope is $scope localFun is ${localFunctions.keys}")
                // 本地动作优先:命中白名单直接执行,模型离线也能用。
                val localCall = A2uiActions.functionCallFrom(component, surface.dataModel, scope)
                Log.d(TAG,"local Call is $localCall")
                if (localCall != null) {
                    localFunctions[localCall.name]?.invoke(localCall)
                } else {
                    // 服务端动作才回传给 Agent。
                    A2uiActions
                        .fromComponent(component, surface.surfaceId, surface.dataModel, scope)
                        ?.let(onAction)
                }
                Unit
            }
            val label: @Composable () -> Unit = {
                val childId = component.string("child")
                if (childId != null) {
                    A2uiNode(
                        surface = surface,
                        componentId = childId,
                        scope = scope,
                        onAction = onAction,
                        onDataChange = onDataChange,
                        localFunctions = localFunctions,
                        ancestors = nextAncestors,
                        depth = depth + 1,
                    )
                } else {
                    Text(surface.dataModel.display(component.properties["text"], scope))
                }
            }
            if (component.string("variant") == "borderless") {
                TextButton(onClick = onClick, modifier = modifier) { label() }
            } else {
                Button(onClick = onClick, modifier = modifier) { label() }
            }
        }

        "CheckBox" -> {
            val path = component.bindingPath("value")
            val checked = surface.dataModel.resolve(component.properties["value"], scope).asBoolean()
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { newValue ->
                        if (path != null) {
                            onDataChange(JsonPointers.resolve(scope, path), JsonPrimitive(newValue))
                        }
                    },
                    enabled = path != null,
                )
                Text(component.string("label").orEmpty())
            }
        }

        "TextField" -> {
            val path = component.bindingPath("value")
            OutlinedTextField(
                value = surface.dataModel.display(component.properties["value"], scope),
                onValueChange = { newValue ->
                    if (path != null) {
                        onDataChange(JsonPointers.resolve(scope, path), JsonPrimitive(newValue))
                    }
                },
                modifier = modifier.fillMaxWidth(),
                label = { Text(component.string("label").orEmpty()) },
                singleLine = true,
                enabled = path != null,
            )
        }

        "Slider" -> {
            val path = component.bindingPath("value")
            val min = component.number("min") ?: 0.0
            val max = component.number("max") ?: 100.0
            val step = component.number("step") ?: 1.0
            val value = surface.dataModel.resolve(component.properties["value"], scope)
                .asDouble(min)
                .coerceIn(min, max)

            Column(modifier = modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        component.string("label").orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "${value.toInt()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = value.toFloat(),
                    onValueChange = { newValue ->
                        if (path != null) {
                            // 整数滑杆写回 Int,避免界面出现 26.0 这样的文案。
                            val value = if (step >= 1.0 && min % 1.0 == 0.0 && max % 1.0 == 0.0) {
                                JsonPrimitive(newValue.roundToInt())
                            } else {
                                JsonPrimitive(newValue)
                            }
                            onDataChange(JsonPointers.resolve(scope, path), value)
                        }
                    },
                    valueRange = min.toFloat()..max.toFloat(),
                    steps = sliderSteps(min, max, step),
                    enabled = path != null,
                )
            }
        }

        "Divider" -> {
            if (component.string("axis") == "vertical") {
                VerticalDivider(modifier = Modifier.height(24.dp))
            } else {
                HorizontalDivider(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
        }

        else -> UnsupportedChip("未支持的组件：${component.type}")
    }
}

/** 解析容器子节点引用;模板形式会为每个数组元素生成独立作用域。 */
private fun childRefs(
    /** 表面状态。 */
    surface: A2uiSurface,
    /** 容器组件。 */
    component: A2uiComponent,
    /** 当前作用域。 */
    scope: String?,
): List<ChildRef> {
    return when (val raw = component.properties["children"]) {
        is JsonArray -> raw
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .take(MAX_CHILDREN)
            .map { ChildRef(it, scope) }

        is JsonObject -> {
            val path = (raw["path"] as? JsonPrimitive)?.contentOrNull ?: return emptyList()
            val templateId = (raw["componentId"] as? JsonPrimitive)?.contentOrNull
                ?: return emptyList()
            val absolute = JsonPointers.resolve(scope, path)
            val array = surface.dataModel.get(absolute) as? JsonArray ?: return emptyList()
            array.indices.take(MAX_CHILDREN).map { index ->
                ChildRef(templateId, "$absolute/$index")
            }
        }

        else -> emptyList()
    }
}

/** 一个子节点引用及其所在作用域。 */
private data class ChildRef(
    /** 子组件 ID。 */
    val id: String,
    /** 子组件作用域。 */
    val scope: String?,
)

/** 读取 value/children 等属性里的绑定路径。 */
private fun A2uiComponent.bindingPath(name: String): String? =
    ((properties[name] as? JsonObject)?.get("path") as? JsonPrimitive)?.contentOrNull

/** 把 A2UI 的 variant 映射到 Material 3 字体。 */
@Composable
private fun textStyle(variant: String?): TextStyle = when (variant) {
    "h1" -> MaterialTheme.typography.headlineLarge
    "h2" -> MaterialTheme.typography.headlineSmall
    "h3" -> MaterialTheme.typography.titleLarge
    "title" -> MaterialTheme.typography.titleMedium
    "caption" -> MaterialTheme.typography.labelSmall
    else -> MaterialTheme.typography.bodyMedium
}

/** 行水平对齐。 */
private fun horizontalArrangement(value: String?): Arrangement.Horizontal = when (value) {
    "center" -> Arrangement.Center
    "end" -> Arrangement.End
    "spaceBetween" -> Arrangement.SpaceBetween
    "spaceAround" -> Arrangement.SpaceAround
    else -> Arrangement.spacedBy(8.dp)
}

/** 行垂直对齐。 */
private fun verticalAlignment(value: String?): Alignment.Vertical = when (value) {
    "center" -> Alignment.CenterVertically
    "bottom" -> Alignment.Bottom
    else -> Alignment.Top
}

/** 列垂直分布。 */
private fun verticalArrangement(value: String?): Arrangement.Vertical = when (value) {
    "center" -> Arrangement.Center
    "end" -> Arrangement.Bottom
    "spaceBetween" -> Arrangement.SpaceBetween
    else -> Arrangement.spacedBy(10.dp)
}

/** 计算 Slider 的中间刻度数量。 */
private fun sliderSteps(min: Double, max: Double, step: Double): Int {
    if (step <= 0.0) return 0
    return (((max - min) / step) - 1).toInt().coerceAtLeast(0)
}

/** 未知组件或危险引用的占位提示。 */
@Composable
private fun UnsupportedChip(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.error,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            message,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
