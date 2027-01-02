package com.moneyflow.pulse.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Point
import com.moneyflow.pulse.domain.Slice
import com.moneyflow.pulse.ui.theme.Fin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

@Composable
private fun rememberGrow(key: Any?): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(key) { a.snapTo(0f); a.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    return a.value
}

/** Interactive donut: tap a slice to focus it; centre shows the focused slice or the total. */
@Composable
fun DonutChart(slices: List<Slice>, modifier: Modifier = Modifier, centerLabel: String = "Total") {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    var sel by remember(slices) { mutableIntStateOf(-1) }
    val grow = rememberGrow(slices)
    Box(modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.size(220.dp).pointerInput(slices) {
                detectTapGestures { o ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = hypot(o.x - c.x, o.y - c.y)
                    if (r < size.width * .26f || r > size.width / 2f) { sel = -1; return@detectTapGestures }
                    var ang = Math.toDegrees(atan2((o.y - c.y).toDouble(), (o.x - c.x).toDouble())) + 90
                    if (ang < 0) ang += 360
                    var acc = 0.0
                    sel = slices.indexOfFirst { s -> acc += s.value * 360.0 / total; ang <= acc }.let { if (it == sel) -1 else it }
                }
            }
        ) {
            val stroke = size.width * .15f
            var start = -90f
            slices.forEachIndexed { i, s ->
                val sweep = (s.value * 360f / total) * grow
                val focused = i == sel
                val w = if (focused) stroke * 1.25f else stroke
                val inset = w / 2 + (if (focused) 0f else stroke * .12f)
                drawArc(
                    color = Fin.catColor(s.colorIndex).copy(alpha = if (sel == -1 || focused) 1f else .35f),
                    startAngle = start + 1f, sweepAngle = (sweep - 2f).coerceAtLeast(.5f), useCenter = false,
                    topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(w, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        val s = slices.getOrNull(sel)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(s?.let { "${it.emoji} ${it.label}" } ?: centerLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(120.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(Money.compact(s?.value ?: total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            if (s != null) Text("%.1f%%".format(s.value * 100.0 / total), style = MaterialTheme.typography.labelMedium, color = Fin.catColor(s.colorIndex))
        }
    }
}

@Composable
fun Legend(slices: List<Slice>) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        slices.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(Fin.catColor(s.colorIndex)))
                Spacer(Modifier.width(8.dp))
                Text("${s.emoji} ${s.label}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("%.0f%%".format(s.value * 100.0 / total), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(10.dp))
                Text(Money.format(s.value, false), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Grouped bars: a (green, income) and b (rose, expense) per point. Tap a group for exact values. */
@Composable
fun BarChart(points: List<Point>, modifier: Modifier = Modifier, colorA: Color = Fin.income, colorB: Color = Fin.expense, single: Boolean = false) {
    var sel by remember(points) { mutableIntStateOf(points.lastIndex) }
    val grow = rememberGrow(points)
    val maxV = max(1L, points.maxOfOrNull { max(it.a, it.b) } ?: 1L)
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        points.getOrNull(sel)?.let { p ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.label, style = MaterialTheme.typography.labelLarge)
                Text((if (single) "" else "In ") + Money.format(p.a, false), color = colorA, style = MaterialTheme.typography.labelLarge)
                if (!single) Text("Out " + Money.format(p.b, false), color = colorB, style = MaterialTheme.typography.labelLarge)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(170.dp).pointerInput(points) {
            detectTapGestures { o -> if (points.isNotEmpty()) sel = (o.x / (size.width / points.size)).toInt().coerceIn(0, points.lastIndex) }
        }) {
            val n = points.size.coerceAtLeast(1)
            val slot = size.width / n
            for (k in 1..3) { val y = size.height * k / 4f; drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f) }
            points.forEachIndexed { i, p ->
                val x0 = i * slot
                if (i == sel) drawRoundRect(colorA.copy(.08f), Offset(x0 + 2, 0f), Size(slot - 4, size.height), CornerRadius(14f))
                val bw = if (single) slot * .5f else slot * .3f
                val ha = size.height * .92f * p.a / maxV * grow
                val left = if (single) x0 + (slot - bw) / 2 else x0 + slot * .18f
                drawRoundRect(Brush.verticalGradient(listOf(colorA, colorA.copy(.6f))), Offset(left, size.height - ha), Size(bw, ha), CornerRadius(10f))
                if (!single) {
                    val hb = size.height * .92f * p.b / maxV * grow
                    drawRoundRect(Brush.verticalGradient(listOf(colorB, colorB.copy(.6f))), Offset(x0 + slot * .52f, size.height - hb), Size(bw, hb), CornerRadius(10f))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val step = if (points.size > 8) (points.size + 5) / 6 else 1
            points.forEachIndexed { i, p ->
                Text(if (i % step == 0) p.label else "", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** Smooth line with gradient fill; tap anywhere to read the nearest value. Supports negatives (e.g. savings). */
@Composable
fun LineChart(points: List<Point>, color: Color, modifier: Modifier = Modifier, valueLabel: (Long) -> String = { Money.format(it, false) }) {
    var sel by remember(points) { mutableIntStateOf(points.lastIndex) }
    val grow = rememberGrow(points)
    val maxV = max(1L, points.maxOfOrNull { it.a } ?: 1L)
    val minV = minOf(0L, points.minOfOrNull { it.a } ?: 0L)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val dot = MaterialTheme.colorScheme.surface
    Column(modifier) {
        points.getOrNull(sel)?.let { Text("${it.label}: ${valueLabel(it.a)}", style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.padding(bottom = 6.dp)) }
        Canvas(Modifier.fillMaxWidth().height(150.dp).pointerInput(points) {
            detectTapGestures { o -> if (points.size > 1) sel = ((o.x / size.width) * (points.size - 1) + .5f).toInt().coerceIn(0, points.lastIndex) }
        }) {
            if (points.isEmpty()) return@Canvas
            val range = (maxV - minV).toFloat()
            fun y(v: Long) = size.height - (v - minV) / range * size.height * .9f - size.height * .05f
            fun x(i: Int) = if (points.size == 1) size.width / 2 else i * size.width / (points.size - 1)
            for (k in 1..3) { val gy = size.height * k / 4f; drawLine(grid, Offset(0f, gy), Offset(size.width, gy), 1f) }
            if (minV < 0) drawLine(grid.copy(alpha = 1f), Offset(0f, y(0)), Offset(size.width, y(0)), 2f)
            val path = Path()
            val visible = (points.size * grow).toInt().coerceAtLeast(1)
            points.take(visible).forEachIndexed { i, p ->
                val px = x(i); val py = y(p.a)
                if (i == 0) path.moveTo(px, py) else {
                    val prevX = x(i - 1); val prevY = y(points[i - 1].a); val mid = (prevX + px) / 2
                    path.cubicTo(mid, prevY, mid, py, px, py)
                }
            }
            val fill = Path().apply { addPath(path); lineTo(x(visible - 1), size.height); lineTo(x(0), size.height); close() }
            drawPath(fill, Brush.verticalGradient(listOf(color.copy(.35f), color.copy(0f))))
            drawPath(path, color, style = Stroke(6f, cap = StrokeCap.Round))
            points.getOrNull(sel)?.takeIf { sel < visible }?.let { p ->
                drawCircle(color, 11f, Offset(x(sel), y(p.a))); drawCircle(dot, 5f, Offset(x(sel), y(p.a)))
            }
        }
        if (points.size > 1) Row(Modifier.fillMaxWidth()) {
            Text(points.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(points.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Single stacked bar for distributions (payment methods). */
@Composable
fun StackBar(parts: List<Pair<String, Long>>, colors: List<Color>) {
    val total = parts.sumOf { it.second }.coerceAtLeast(1)
    val grow = rememberGrow(parts)
    Column {
        Canvas(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp))) {
            var x = 0f
            parts.forEachIndexed { i, (_, v) ->
                val w = size.width * v / total * grow
                drawRect(colors[i % colors.size], Offset(x, 0f), Size(w, size.height)); x += w
            }
        }
        Spacer(Modifier.height(10.dp))
        parts.forEachIndexed { i, (k, v) ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(colors[i % colors.size]))
                Spacer(Modifier.width(8.dp))
                Text(k, Modifier.weight(1f))
                Text("%.0f%%  ".format(v * 100.0 / total), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(Money.format(v, false), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Circular progress ring for goals/budgets. */
@Composable
fun Ring(fraction: Float, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    val grow = rememberGrow(fraction)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.minDimension * .11f
            val tl = Offset(w / 2, w / 2); val sz = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
            drawArc(Brush.sweepGradient(listOf(color.copy(.6f), color, color.copy(.6f))), -90f, 360f * fraction.coerceIn(0f, 1f) * grow, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

