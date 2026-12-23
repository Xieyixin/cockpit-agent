package com.leo.cockpitagent.study

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 初级自定义
// 自定义带阴影的圆角背景
fun Modifier.shadowBackground(
    color: Color,
    cornerRadius: Dp = 8.dp,
    shadowElevation: Dp = 4.dp
): Modifier = composed {
    // 可以在这里使用 remember 和 CompositionLocal
    val density = LocalDensity.current
    val shadowPx = with(density) { shadowElevation.toPx() }

    remember(color, cornerRadius, shadowElevation) {
        Modifier
            .shadow(shadowElevation, RoundedCornerShape(cornerRadius))
            .background(color, RoundedCornerShape(cornerRadius))
            .padding(cornerRadius)
    }
}



// 中级自定义：实现 Modifier.NodeElement 适用于需要自定义测量、布局或绘制的场景
// 自定义绘制对角线的 Modifier
class DiagonalLineElement(
    private val color: Color,
    private val strokeWidth: Float
) : ModifierNodeElement<DiagonalLineNode>() {

    override fun create(): DiagonalLineNode =
        DiagonalLineNode(color, strokeWidth)

    override fun update(node: DiagonalLineNode) {
        node.color = color
        node.strokeWidth = strokeWidth
    }

    override fun hashCode(): Int =
        color.hashCode() * 31 + strokeWidth.hashCode()

    override fun equals(other: Any?): Boolean =
        other is DiagonalLineElement &&
                other.color == color &&
                other.strokeWidth == strokeWidth
}

class DiagonalLineNode(
    var color: Color,
    var strokeWidth: Float
) : Modifier.Node(), DrawModifierNode {

    override fun ContentDrawScope.draw() {
        // 先绘制内容
        drawContent()

        // 再绘制对角线
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
            strokeWidth = strokeWidth
        )
    }
}

// 使用扩展函数
fun Modifier.diagonalLine(
    color: Color,
    strokeWidth: Float = 2f
): Modifier = this.then(DiagonalLineElement(color, strokeWidth))


/**
 *  高级自定义：LayoutModifier
 * 适用于需要自定义测量和布局逻辑的场景：
 */
// 自定义 AspectRatio Modifier（保持宽高比）
class AspectRatioElement(
    private val ratio: Float
) : ModifierNodeElement<AspectRatioNode>() {
    override fun create() = AspectRatioNode(ratio)
    override fun update(node: AspectRatioNode) {
        node.ratio = ratio
    }

    override fun hashCode(): Int {
        return 1
    }

    override fun equals(other: Any?): Boolean {
        return true
    }
}

@Composable
fun ComposeTest(){
    var count by remember { mutableStateOf(0) }
    Button(onClick = {count++}) { }
}


class AspectRatioNode(var ratio: Float) :
    Modifier.Node(),
    LayoutModifierNode {

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        // 根据约束计算合适的尺寸
        val width = constraints.maxWidth
        val height = (width / ratio).toInt()

        // 确保不超过最大高度
        val finalHeight = if (height > constraints.maxHeight) {
            constraints.maxHeight
        } else {
            height
        }

        // 重新计算宽度以保持比例
        val finalWidth = (finalHeight * ratio).toInt()

        // 测量子元素
        val placeable = measurable.measure(
            Constraints.fixed(finalWidth, finalHeight)
        )

        return layout(finalWidth, finalHeight) {
            placeable.placeRelative(0, 0)
        }
    }
}

