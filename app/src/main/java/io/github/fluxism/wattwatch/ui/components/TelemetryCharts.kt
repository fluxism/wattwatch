package io.github.fluxism.wattwatch.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.fluxism.wattwatch.data.model.BatteryTelemetrySample
import io.github.fluxism.wattwatch.shizuku.AppPolicyState
import io.github.fluxism.wattwatch.ui.theme.WattColors
import io.github.fluxism.wattwatch.ui.theme.WattType
import kotlin.math.abs
import kotlin.math.max

@Composable
fun TelemetryCard(
    modifier: Modifier = Modifier,
    containerColor: Color = WattColors.SurfaceCard,
    borderColor: Color = WattColors.BorderHairline,
    contentPadding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    fgColor: Color,
    bgColor: Color,
    borderColor: Color = fgColor.copy(alpha = 0.22f),
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                androidx.compose.material3.Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = fgColor,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SectionHeader(
    help: HelpTopic,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HelpLink(help, Modifier.weight(1f)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun MetricWell(
    help: HelpTopic,
    label: String,
    value: String,
    valueColor: Color = WattColors.InkPrimary,
    subtext: String? = null,
    modifier: Modifier = Modifier,
) {
    HelpLink(help, modifier, showIcon = false) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(WattColors.CanvasBg)
                .border(1.dp, WattColors.BorderHairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = WattType.MetricMono.copy(color = valueColor),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtext != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtext,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun OffenderScorePill(score: Int, modifier: Modifier = Modifier) {
    val (fg, bg, border) = when {
        score >= 70 -> Triple(WattColors.Crimson, WattColors.CrimsonSoft, WattColors.CrimsonBorder)
        score >= 45 -> Triple(WattColors.Amber, WattColors.AmberSoft, WattColors.AmberBorder)
        score >= 20 -> Triple(WattColors.Cobalt, WattColors.CobaltSoft, WattColors.CobaltBorder)
        else -> Triple(WattColors.Emerald, WattColors.EmeraldSoft, WattColors.EmeraldBorder)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Text(
            text = score.toString(),
            style = WattType.CompactMono.copy(color = fg, fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun AppIconBadge(
    bitmap: Bitmap?,
    appName: String,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    val shape = RoundedCornerShape(12.dp)
    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = appName,
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(WattColors.SurfaceMuted)
                .border(1.dp, WattColors.BorderHairline, shape),
        )
    } else {
        val initial = appName.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(WattColors.CobaltSoft)
                .border(1.dp, WattColors.CobaltBorder, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium.copy(color = WattColors.Cobalt),
            )
        }
    }
}

/**
 * Smooth live power/current sparkline drawn directly with Compose Canvas.
 */
@Composable
fun LivePowerSparkline(
    samples: List<BatteryTelemetrySample>,
    modifier: Modifier = Modifier,
) {
    val latest = samples.lastOrNull()
    val lineColor = when {
        latest == null -> WattColors.Cobalt
        latest.isCharging -> WattColors.Emerald
        abs(latest.powerWatts) >= 4.5 -> WattColors.Crimson
        abs(latest.powerWatts) >= 2.2 -> WattColors.Amber
        else -> WattColors.Cobalt
    }

    val magnitudes = remember(samples) {
        samples.map { abs(it.powerWatts).toFloat() }
    }
    val peak = magnitudes.maxOrNull() ?: 0f
    val avg = if (magnitudes.isNotEmpty()) magnitudes.average().toFloat() else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WattColors.CanvasBg)
                .border(1.dp, WattColors.BorderHairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            val gridLineColor = WattColors.BorderHairline
            val endpointHaloColor = WattColors.SurfaceCard
            Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
                val w = size.width
                val h = size.height

                // Subtle horizontal reference grid lines
                for (i in 0..2) {
                    val y = h * (i / 2f)
                    drawLine(
                        color = gridLineColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                if (magnitudes.size < 2) return@Canvas

                val maxVal = max(magnitudes.maxOrNull() ?: 1f, 0.8f) * 1.15f
                val stepX = w / (magnitudes.size - 1).coerceAtLeast(1)

                val points = magnitudes.mapIndexed { idx, v ->
                    val x = idx * stepX
                    val y = h - ((v / maxVal).coerceIn(0f, 1f) * (h - 6.dp.toPx())) - 3.dp.toPx()
                    Offset(x, y)
                }

                val strokePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        val p0 = points[i - 1]
                        val p1 = points[i]
                        val midX = (p0.x + p1.x) / 2f
                        cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                    }
                }

                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(points.last().x, h)
                    lineTo(points.first().x, h)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.22f), lineColor.copy(alpha = 0.01f))
                    ),
                )

                drawPath(
                    path = strokePath,
                    color = lineColor,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )

                // Live endpoint pulse indicator
                val end = points.last()
                drawCircle(
                    color = lineColor.copy(alpha = 0.20f),
                    radius = 8.dp.toPx(),
                    center = end,
                )
                drawCircle(
                    color = endpointHaloColor,
                    radius = 4.5.dp.toPx(),
                    center = end,
                )
                drawCircle(
                    color = lineColor,
                    radius = 3.dp.toPx(),
                    center = end,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "AVG ${"%.2f".format(avg)} W",
                style = WattType.MicroMono,
            )
            Text(
                text = "${samples.size} samples",
                style = WattType.MicroMono,
            )
            Text(
                text = "PEAK ${"%.2f".format(peak)} W",
                style = WattType.MicroMono,
            )
        }
    }
}

/**
 * Horizontal segmented bar illustrating Deep Sleep vs Screen-Off Awake vs Screen On.
 */
@Composable
fun DeepSleepSegmentedBar(
    deepSleepMs: Long,
    screenOffAwakeMs: Long,
    screenOnMs: Long,
    modifier: Modifier = Modifier,
) {
    val total = (deepSleepMs + screenOffAwakeMs + screenOnMs).coerceAtLeast(1L)
    val deepFrac = (deepSleepMs.toFloat() / total).coerceIn(0f, 1f)
    val awakeFrac = (screenOffAwakeMs.toFloat() / total).coerceIn(0f, 1f)
    val screenFrac = (screenOnMs.toFloat() / total).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(WattColors.SurfaceMuted),
        ) {
            if (deepFrac > 0.005f) {
                Box(
                    Modifier
                        .weight(deepFrac)
                        .height(14.dp)
                        .background(WattColors.Emerald)
                )
            }
            if (awakeFrac > 0.005f) {
                Box(
                    Modifier
                        .weight(awakeFrac)
                        .height(14.dp)
                        .background(WattColors.Crimson)
                )
            }
            if (screenFrac > 0.005f) {
                Box(
                    Modifier
                        .weight(screenFrac)
                        .height(14.dp)
                        .background(WattColors.Cobalt)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LegendDot("Deep Sleep", "${"%.0f".format(deepFrac * 100)}%", WattColors.Emerald)
            LegendDot("Screen-Off Awake", "${"%.0f".format(awakeFrac * 100)}%", WattColors.Crimson)
            LegendDot("Screen On", "${"%.0f".format(screenFrac * 100)}%", WattColors.Cobalt)
        }
    }
}

@Composable
private fun LegendDot(label: String, pct: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall)
        Text(text = pct, style = WattType.MicroMono.copy(color = WattColors.InkPrimary, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun HorizontalBarRow(
    label: String,
    valueText: String,
    fraction: Float,
    barColor: Color,
    secondaryText: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = valueText,
                style = WattType.CompactMono.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        if (secondaryText != null) {
            Text(
                text = secondaryText,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(WattColors.SurfaceMuted),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor),
            )
        }
    }
}

fun standbyBucketShortName(bucket: Int): String = when {
    bucket <= AppPolicyState.BUCKET_EXEMPTED -> "EXEMPT"
    bucket <= AppPolicyState.BUCKET_ACTIVE -> "ACTIVE"
    bucket <= AppPolicyState.BUCKET_WORKING_SET -> "WORKING"
    bucket <= AppPolicyState.BUCKET_FREQUENT -> "FREQUENT"
    bucket <= AppPolicyState.BUCKET_RARE -> "RARE"
    bucket <= AppPolicyState.BUCKET_RESTRICTED -> "RESTRICTED"
    else -> "NEVER"
}

@Composable
fun StandbyBucketChip(bucket: Int) {
    val (fg, bg) = when {
        bucket >= AppPolicyState.BUCKET_RESTRICTED -> WattColors.Crimson to WattColors.CrimsonSoft
        bucket >= AppPolicyState.BUCKET_RARE -> WattColors.Amber to WattColors.AmberSoft
        bucket <= AppPolicyState.BUCKET_EXEMPTED -> WattColors.Violet to WattColors.VioletSoft
        else -> WattColors.InkSecondary to WattColors.SurfaceMuted
    }
    StatusPill(
        text = standbyBucketShortName(bucket),
        fgColor = fg,
        bgColor = bg,
    )
}

@Composable
fun ActiveWakeLockDot() {
    StatusPill(
        text = "WL",
        fgColor = WattColors.Crimson,
        bgColor = WattColors.CrimsonSoft,
        icon = Icons.Rounded.Bolt,
    )
}

@Composable
fun QuarantinedBadge(label: String = "Quarantined") {
    StatusPill(
        text = label,
        fgColor = WattColors.Cobalt,
        bgColor = WattColors.CobaltSoft,
        icon = Icons.Rounded.Shield,
    )
}

@Composable
fun SuspendedBadge(label: String = "Suspended") {
    StatusPill(
        text = label,
        fgColor = WattColors.Violet,
        bgColor = WattColors.VioletSoft,
        icon = Icons.Rounded.AcUnit,
    )
}
