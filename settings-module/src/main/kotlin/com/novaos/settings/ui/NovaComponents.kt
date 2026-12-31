package com.novaos.settings.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaos.launcher.core.model.CapabilityDescriptor
import com.novaos.launcher.core.model.CapabilityTier

object NovaPalette {
    val BgAmoled = Color(0xFF05070B)
    val BgDark = Color(0xFF0C111B)
    val Surface = Color(0xFF121826)
    val SurfaceElevated = Color(0xFF192234)
    val Border = Color(0x18FFFFFF)
    val TextPrimary = Color(0xFFF3F7FC)
    val TextSecondary = Color(0xFF94A3B8)
    val TierA = Color(0xFF26F5C4)
    val TierB = Color(0xFFFFB74D)
    val TierC = Color(0xFFFF7043)
    val Danger = Color(0xFFFF5C72)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    surfaceColor: Color = NovaPalette.Surface.copy(alpha = 0.82f),
    borderColor: Color = NovaPalette.Border,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(surfaceColor)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            letterSpacing = 1.4.sp,
            fontWeight = FontWeight.SemiBold,
            color = NovaPalette.TextSecondary
        ),
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp, top = 4.dp)
    )
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    subtitle: String? = null,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(NovaPalette.SurfaceElevated.copy(alpha = 0.7f))
            .border(1.dp, NovaPalette.Border, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = NovaPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = NovaPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ProgressMeter(
    label: String,
    valueLabel: String,
    progress: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 12.sp, color = NovaPalette.TextSecondary)
            Text(valueLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.65f))))
            )
        }
    }
}

@Composable
fun SparklineChart(
    values: List<Float>,
    maxValue: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.04f))
    ) {
        if (values.size < 2) return@Canvas
        val safeMax = maxValue.coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = idx * stepX
            val norm = (v / safeMax).coerceIn(0f, 1f)
            val y = size.height - (norm * (size.height - 10f)) - 5f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = accent,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )
        // subtle baseline
        drawLine(
            color = Color.White.copy(alpha = 0.08f),
            start = Offset(0f, size.height - 1f),
            end = Offset(size.width, size.height - 1f),
            strokeWidth = 1f
        )
    }
}

@Composable
fun SettingToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = NovaPalette.TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, fontSize = 12.sp, color = NovaPalette.TextSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NovaPalette.BgAmoled,
                checkedTrackColor = accent
            )
        )
    }
}

@Composable
fun SettingSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = NovaPalette.TextPrimary)
            Text(valueLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
            )
        )
    }
}

@Composable
fun SettingNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    badge: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NovaPalette.Surface.copy(alpha = 0.85f))
            .border(1.dp, NovaPalette.Border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                if (!badge.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(subtitle, fontSize = 12.sp, color = NovaPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(NovaIcons.ChevronRight, contentDescription = null, tint = NovaPalette.TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun PillButton(
    text: String,
    accent: Color,
    filled: Boolean = true,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> Color.White.copy(alpha = 0.08f)
        filled -> accent
        else -> accent.copy(alpha = 0.14f)
    }
    val fg = when {
        !enabled -> NovaPalette.TextSecondary
        filled -> NovaPalette.BgAmoled
        else -> accent
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

@Composable
fun TierBadge(tier: CapabilityTier, implemented: Boolean) {
    val color = when (tier) {
        CapabilityTier.TIER_A_APP_SPACE -> NovaPalette.TierA
        CapabilityTier.TIER_B_PRIVILEGED -> NovaPalette.TierB
        CapabilityTier.TIER_C_AOSP_KERNEL -> NovaPalette.TierC
    }
    val text = if (implemented) "${tier.code} · ACTIVE" else "${tier.code} · FUTURE"
    Text(
        text = text,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun CapabilityMatrixCard(
    title: String = "Architecture Capability Boundaries",
    capabilities: List<CapabilityDescriptor>
) {
    GlassCard {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
        Spacer(Modifier.height(10.dp))
        capabilities.forEachIndexed { idx, cap ->
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        cap.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = NovaPalette.TextPrimary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    TierBadge(cap.tier, cap.implemented)
                }
                Spacer(Modifier.height(2.dp))
                Text(cap.detail, fontSize = 11.sp, color = NovaPalette.TextSecondary)
                if (idx != capabilities.lastIndex) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
fun ChipSelectorRow(
    items: List<String>,
    selectedIndex: Int,
    accent: Color,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) accent else Color.White.copy(alpha = 0.07f))
                    .border(
                        1.dp,
                        if (selected) accent else NovaPalette.Border,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) NovaPalette.BgAmoled else NovaPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DisclaimerBanner(text: String, tint: Color = NovaPalette.TierB) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(NovaIcons.Info, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp).padding(top = 1.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 11.5.sp, color = NovaPalette.TextPrimary.copy(alpha = 0.92f), lineHeight = 16.sp)
    }
}
