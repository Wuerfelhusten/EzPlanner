package com.moddingforge.ezplanner.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.SankeyData
import com.moddingforge.ezplanner.domain.SankeyLayout
import com.moddingforge.ezplanner.domain.SankeyNode
import com.moddingforge.ezplanner.domain.SankeyRole
import com.moddingforge.ezplanner.ui.i18n.Builtins
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val TypePalette = listOf(0xFFFFB454, 0xFFB18CFF, 0xFFFF6B6B, 0xFF4DD0E1, 0xFFFF7A9A, 0xFFA5D66F, 0xFFFFD54F)

/**
 * Sankey diagram: columns of nodes (height = amount) connected by bands (width = amount).
 * Labels sit right of each node and never overlap: every node gets at least the height of its
 * label, and with many nodes the chart grows. Wider than the screen when there are many columns,
 * then it scrolls horizontally.
 */
@Composable
fun SankeyChart(
    data: SankeyData,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    /** Applied to the full-size drawing (inside the scroll), e.g. to record it for sharing. */
    captureModifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val money = Ez.money
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val pill = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
    val totalColor = MaterialTheme.colorScheme.primary

    // Nodes the app names itself get their text from the role; user names follow the language
    // only when they are built-in names.
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val roleLabels = mapOf(
        SankeyRole.INCOME to stringResource(R.string.analytics_income),
        SankeyRole.OTHER_INCOME to stringResource(R.string.analytics_sankey_other_income),
        SankeyRole.FROM_POTS to stringResource(R.string.analytics_from_pots),
        SankeyRole.FROM_DEPOT to stringResource(R.string.analytics_from_depot),
        SankeyRole.FROM_DEBTS to stringResource(R.string.analytics_from_debts),
        SankeyRole.DEBTS to stringResource(R.string.analytics_to_debts),
        SankeyRole.DEBT_POT to stringResource(R.string.analytics_to_debts),
        SankeyRole.CARRY_OVER to stringResource(R.string.analytics_sankey_carry_over),
        SankeyRole.DEFICIT to stringResource(R.string.analytics_sankey_from_account),
        SankeyRole.TOTAL to stringResource(R.string.analytics_sankey_total),
        SankeyRole.EXPENSE_TYPE to stringResource(R.string.analytics_no_type),
        SankeyRole.SAVING to stringResource(R.string.analytics_sankey_saving),
        SankeyRole.POT to stringResource(R.string.analytics_sankey_saving),
        SankeyRole.REST to stringResource(R.string.analytics_left_over),
        SankeyRole.CATEGORY to stringResource(R.string.analytics_no_category),
    )
    val labels = remember(data, configuration, roleLabels) {
        data.nodes.associate { n -> n.key to (n.label?.let { Builtins.localize(context, it) } ?: roleLabels[n.role].orEmpty()) }
    }

    val columns = (data.nodes.maxOfOrNull { it.column } ?: 0) + 1
    val typeKeys = data.nodes.filter { it.role == SankeyRole.EXPENSE_TYPE }.map { it.key }
    fun colorOf(key: String): Color {
        val n = data.nodes.first { it.key == key }
        n.color?.let { return Color(it.toInt()) }
        return when (n.role) {
            SankeyRole.INCOME -> money.income
            SankeyRole.OTHER_INCOME -> money.income.copy(alpha = 0.7f)
            SankeyRole.FROM_POTS, SankeyRole.SAVING, SankeyRole.POT -> money.transfer
            SankeyRole.INVESTING, SankeyRole.FROM_DEPOT -> Color(0xFF3FB8AF)
            SankeyRole.DEBTS, SankeyRole.DEBT_POT, SankeyRole.FROM_DEBTS -> Color(0xFFD98E5F)
            SankeyRole.DEFICIT -> money.expense
            SankeyRole.TOTAL -> totalColor
            SankeyRole.REST, SankeyRole.CARRY_OVER -> Color(0xFF8FA3B8)
            SankeyRole.EXPENSE_TYPE -> Color(TypePalette[typeKeys.indexOf(key).coerceAtLeast(0) % TypePalette.size].toInt())
            SankeyRole.CATEGORY -> muted
        }
    }

    BoxWithConstraints(modifier) {
        val nodeW = 12.dp
        // With categories the chart scrolls anyway: wide enough for long names in a large font.
        val labelW = if (columns <= 3) 96.dp else 100.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
        // Three columns fit the screen; with categories (four) the chart scrolls.
        val minGap = if (columns <= 3) 84.dp else 128.dp
        val fitGap = if (columns > 1) (maxWidth - nodeW - labelW) / (columns - 1) else 0.dp
        val colGap = if (scrollable) maxOf(minGap, fitGap) else fitGap
        val width = colGap * (columns - 1) + nodeW + labelW
        val density = LocalDensity.current
        val byColumn = (0 until columns).map { c -> data.nodes.filter { it.column == c } }
        val values = data.nodes.associate { it.key to data.value(it.key) }
        val texts = with(density) {
            data.nodes.associate { n ->
                // The last column has the reserved label width, the others the gap to the next column.
                val maxLabel = if (n.column == columns - 1) labelW.toPx() - 8.dp.toPx() else (colGap - nodeW).toPx() - 8.dp.toPx()
                n.key to (
                    measurer.measure(
                        labels.getValue(n.key),
                        TextStyle(color = onSurface, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 2,
                        constraints = Constraints(maxWidth = maxLabel.toInt().coerceAtLeast(1)),
                    ) to measurer.measure(Money.format(values.getValue(n.key)), TextStyle(color = muted, fontSize = 10.sp), maxLines = 1)
                    )
            }
        }
        fun labelHeight(n: SankeyNode) = texts.getValue(n.key).let { (name, amount) -> (name.size.height + amount.size.height).toFloat() }
        val gapPx = with(density) { 10.dp.toPx() }
        // Room for all labels plus some for the amounts themselves.
        val needed = byColumn.maxOf { col -> col.sumOf { labelHeight(it).toDouble() } + gapPx * (col.size - 1) }
        val height = maxOf(360.dp, with(density) { needed.toFloat().toDp() } + 140.dp)
        val canvasModifier = Modifier.width(width).height(height)
        val scrollModifier = if (scrollable && width > maxWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier

        Canvas(scrollModifier.then(captureModifier).then(canvasModifier)) {
            val nw = nodeW.toPx()
            val cg = colGap.toPx()
            val h = size.height
            val slots = byColumn.map { col -> col.map { SankeyLayout.Slot(it.key, values.getValue(it.key), labelHeight(it)) } }
            val scale = SankeyLayout.scale(slots, h, gapPx)
            val top = SankeyLayout.tops(slots, h, gapPx, scale)
            val height = values.mapValues { SankeyLayout.barHeight(it.value, scale) }
            val column = data.nodes.associate { it.key to it.column }
            fun x(key: String) = column.getValue(key) * cg

            // Bands: ordered by the position of the other end to avoid crossings.
            val outOffset = mutableMapOf<String, Float>()
            val inOffset = mutableMapOf<String, Float>()
            val ordered = data.links.sortedWith(compareBy({ column.getValue(it.from) }, { top.getValue(it.from) }, { top.getValue(it.to) }))
            ordered.forEach { l ->
                val bh = (l.value * scale).toFloat()
                val sx = x(l.from) + nw
                val sy = top.getValue(l.from) + (outOffset[l.from] ?: 0f)
                val tx = x(l.to)
                val ty = top.getValue(l.to) + (inOffset[l.to] ?: 0f)
                outOffset[l.from] = (outOffset[l.from] ?: 0f) + bh
                inOffset[l.to] = (inOffset[l.to] ?: 0f) + bh
                val mx = (sx + tx) / 2
                val path = Path().apply {
                    moveTo(sx, sy)
                    cubicTo(mx, sy, mx, ty, tx, ty)
                    lineTo(tx, ty + bh)
                    cubicTo(mx, ty + bh, mx, sy + bh, sx, sy + bh)
                    close()
                }
                val c = if (column.getValue(l.from) == 0) colorOf(l.from) else colorOf(l.to)
                drawPath(path, c.copy(alpha = 0.38f))
            }

            data.nodes.forEach { n ->
                drawRoundRect(
                    colorOf(n.key),
                    topLeft = Offset(x(n.key), top.getValue(n.key)),
                    size = Size(nw, height.getValue(n.key)),
                    cornerRadius = CornerRadius(3f, 3f),
                )
            }

            // Labels with a pill background so they stay readable over the bands.
            data.nodes.forEach { n ->
                val (nameLayout, amountLayout) = texts.getValue(n.key)
                val w = maxOf(nameLayout.size.width, amountLayout.size.width).toFloat()
                val th = (nameLayout.size.height + amountLayout.size.height).toFloat()
                val lx = x(n.key) + nw + 4.dp.toPx()
                val ly = (top.getValue(n.key) + height.getValue(n.key) / 2 - th / 2).coerceIn(0f, h - th)
                val p = 3.dp.toPx()
                drawRoundRect(pill, Offset(lx - p, ly - p / 2), Size(w + 2 * p, th + p), CornerRadius(6f, 6f))
                drawText(nameLayout, topLeft = Offset(lx, ly))
                drawText(amountLayout, topLeft = Offset(lx, ly + nameLayout.size.height))
            }
        }
    }
}

/** Saves [image] as PNG in the cache and opens the share sheet. */
suspend fun shareImage(context: Context, image: ImageBitmap, fileName: String, title: String) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        File(dir, fileName).also { f -> f.outputStream().use { image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // ClipData carries the read grant to the share sheet itself (preview) and to the target app.
    send.clipData = android.content.ClipData.newRawUri(title, uri)
    context.startActivity(Intent.createChooser(send, title))
}
