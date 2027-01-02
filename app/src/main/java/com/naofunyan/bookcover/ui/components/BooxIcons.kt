package com.naofunyan.bookcover.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun rememberReplaceImageIcon(): ImageVector = remember {
    ImageVector.Builder(
        name = "ReplaceImage",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20f, 6f)
            horizontalLineToRelative(-8f)
            lineToRelative(-2f, -2f)
            horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineToRelative(12f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(16f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(8f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            close()
            moveTo(20f, 18f)
            horizontalLineTo(4f)
            verticalLineTo(6f)
            horizontalLineToRelative(5.17f)
            lineToRelative(2f, 2f)
            horizontalLineTo(20f)
            verticalLineToRelative(10f)
            close()
            moveTo(14.5f, 11f)
            lineTo(11f, 15.51f)
            lineTo(8.5f, 12.5f)
            lineTo(5f, 17f)
            horizontalLineToRelative(14f)
            lineToRelative(-4.5f, -6f)
            close()
        }
    }.build()
}

@Composable
internal fun rememberTrashRemoveIcon(): ImageVector = remember {
    ImageVector.Builder(
        name = "TrashRemove",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 19f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(8f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(7f)
            horizontalLineTo(6f)
            verticalLineToRelative(12f)
            close()
            moveTo(8f, 9f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(10f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            close()
            moveTo(15.5f, 4f)
            lineToRelative(-1f, -1f)
            horizontalLineToRelative(-5f)
            lineToRelative(-1f, 1f)
            horizontalLineTo(5f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(14f)
            verticalLineTo(4f)
            horizontalLineToRelative(-3.5f)
            close()
        }
    }.build()
}

@Composable
internal fun GlobeVectorIcon(tint: Color, size: Dp) {
    val density = LocalDensity.current
    val stroke = remember(density) {
        Stroke(width = with(density) { 1.6.dp.toPx() }, cap = StrokeCap.Square)
    }
    Canvas(modifier = Modifier.size(size)) {
        val r = (this.size.minDimension / 2f) - 1.dp.toPx()
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(color = tint, radius = r, center = c, style = stroke)
        drawLine(
            color = tint,
            start = Offset(c.x - r, c.y),
            end = Offset(c.x + r, c.y),
            strokeWidth = 1.4.dp.toPx()
        )
        drawOval(
            color = tint,
            topLeft = Offset(c.x - r * 0.48f, c.y - r),
            size = Size(r * 0.96f, r * 2f),
            style = stroke
        )
    }
}

@Composable
internal fun Grid2x2Icon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val cell = size.width * 0.34f
        val leftX = size.width * 0.08f
        val rightX = size.width - leftX - cell
        val topY = size.height * 0.08f
        val bottomY = size.height - topY - cell
        val sz = Size(cell, cell)
        drawRect(color = tint, topLeft = Offset(leftX, topY), size = sz)
        drawRect(color = tint, topLeft = Offset(rightX, topY), size = sz)
        drawRect(color = tint, topLeft = Offset(leftX, bottomY), size = sz)
        drawRect(color = tint, topLeft = Offset(rightX, bottomY), size = sz)
    }
}

@Composable
internal fun ChevronStepIcon(
    directionLeft: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val path = remember { Path() }
    val stroke = remember(density) {
        Stroke(
            width = (with(density) { 14.dp.toPx() } * 0.16f).coerceAtLeast(2f),
            cap = StrokeCap.Square,
            join = StrokeJoin.Miter
        )
    }
    Canvas(modifier = modifier.size(14.dp)) {
        path.reset()
        if (directionLeft) {
            path.moveTo(size.width * 0.68f, size.height * 0.18f)
            path.lineTo(size.width * 0.32f, size.height * 0.50f)
            path.lineTo(size.width * 0.68f, size.height * 0.82f)
        } else {
            path.moveTo(size.width * 0.32f, size.height * 0.18f)
            path.lineTo(size.width * 0.68f, size.height * 0.50f)
            path.lineTo(size.width * 0.32f, size.height * 0.82f)
        }
        drawPath(
            path = path,
            color = tint,
            style = stroke
        )
    }
}

@Composable
internal fun ChevronUpDownIcon(
    pointingDown: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp
) {
    val density = LocalDensity.current
    val path = remember { Path() }
    val stroke = remember(density, size) {
        Stroke(
            width = (with(density) { size.toPx() } * 0.16f).coerceAtLeast(2f),
            cap = StrokeCap.Square,
            join = StrokeJoin.Miter
        )
    }
    Canvas(modifier = modifier.size(size)) {
        path.reset()
        if (pointingDown) {
            path.moveTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.34f)
            path.lineTo(this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.66f)
            path.lineTo(this@Canvas.size.width * 0.82f, this@Canvas.size.height * 0.34f)
        } else {
            path.moveTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.66f)
            path.lineTo(this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.34f)
            path.lineTo(this@Canvas.size.width * 0.82f, this@Canvas.size.height * 0.66f)
        }
        drawPath(
            path = path,
            color = tint,
            style = stroke
        )
    }
}

@Composable
internal fun ResetStepIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp
) {
    val density = LocalDensity.current
    val arrowPath = remember { Path() }
    val stroke = remember(density, size) {
        Stroke(
            width = (with(density) { size.toPx() } * 0.14f).coerceAtLeast(1.8f),
            cap = StrokeCap.Square,
            join = StrokeJoin.Miter
        )
    }
    Canvas(modifier = modifier.size(size)) {
        val inset = this.size.minDimension * 0.16f
        val arcDiameter = this.size.minDimension - inset * 2f
        drawArc(
            color = tint,
            startAngle = -140f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(arcDiameter, arcDiameter),
            style = stroke
        )
        val radius = arcDiameter / 2f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val tipX = cx - 0.766f * radius
        val tipY = cy - 0.643f * radius
        val barb = this.size.minDimension * 0.22f
        arrowPath.reset()
        arrowPath.moveTo(tipX, tipY - barb)
        arrowPath.lineTo(tipX, tipY)
        arrowPath.lineTo(tipX + barb, tipY)
        drawPath(
            path = arrowPath,
            color = tint,
            style = stroke
        )
    }
}
