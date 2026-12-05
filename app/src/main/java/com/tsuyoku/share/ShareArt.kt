package com.tsuyoku.share

import com.tsuyoku.ui.components.drawTsuyo
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.tsuyoku.data.BadgeKind
import com.tsuyoku.data.BadgeTier
import com.tsuyoku.ui.badges.drawMedal
import com.tsuyoku.ui.theme.SpaceGrotesk
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The app's colours, for cards. */
internal object CardColors {
    val Royal = Color(0xFF2F27E0)
    val RoyalTop = Color(0xFF2A1FC9)
    val RoyalBottom = Color(0xFF4A45F5)
    val Lime = Color(0xFFD4FF4F)
    val Ink = Color(0xFF12103A)
    val Sky = Color(0xFF3D7BFF)
    val Mint = Color(0xFF39F29A)
    val Night = Color(0xFF05050A)
    val Paper = Color(0xFFF7F5EE)
}

/**
 * Draws one share card (item 10) at the card's real pixel size. The preview and the exported
 * image both call this, so what you see is exactly what's shared. Text sizes are in pixels: the
 * [TextMeasurer] must use a density of 1.
 */
internal class CardPainter(
    private val m: TextMeasurer,
    private val logo: Path,
) {
    fun DrawScope.paint(card: ShareCard, style: ShareStyle, photo: ImageBitmap?) {
        when (style) {
            ShareStyle.NEON -> neon(card)
            ShareStyle.SKY -> sky(card)
            ShareStyle.WATER -> water(card)
            ShareStyle.BLOCKS -> blocks(card)
            ShareStyle.SWITCH -> switch(card)
            ShareStyle.POSTER -> poster(card)
            ShareStyle.RECEIPT -> receipt(card)
            ShareStyle.TRADING -> trading(card)
            ShareStyle.PHOTO -> photo(card, photo)
            ShareStyle.STICKER -> sticker(card)
            ShareStyle.RETRO -> retro(card)
        }
    }

    // ---- shared pieces -------------------------------------------------------------------

    private fun DrawScope.pad() = size.width * 0.075f

    private fun style(px: Float, color: Color, weight: FontWeight = FontWeight.Bold, family: FontFamily = SpaceGrotesk, align: TextAlign = TextAlign.Start, spacing: Float = 0f) =
        TextStyle(color = color, fontSize = px.sp, fontWeight = weight, fontFamily = family, textAlign = align, letterSpacing = spacing.sp, lineHeight = (px * 1.08f).sp)

    /** Draws text with its top-left at (x, y) inside [width]; returns its height. Shrinks to fit one line when [fit]. */
    private fun DrawScope.text(
        s: String, x: Float, y: Float, px: Float, color: Color, width: Float = size.width - 2 * x,
        weight: FontWeight = FontWeight.Bold, align: TextAlign = TextAlign.Start, family: FontFamily = SpaceGrotesk,
        fit: Boolean = false, maxLines: Int = 2, spacing: Float = 0f, stroke: Float = 0f, strokeColor: Color = Color.Black,
    ): Float {
        val c = Constraints(maxWidth = width.roundToInt().coerceAtLeast(1))
        val lines = if (fit) 1 else maxLines
        var fs = px
        var st = style(fs, color, weight, family, align, spacing)
        if (fit) {
            // Shrink until the whole line fits, measured without a width limit (never "1...").
            var guard = 0
            while (m.measure(s, st, softWrap = false, maxLines = 1).size.width > width && fs > 12f && guard++ < 60) {
                fs *= 0.94f
                st = style(fs, color, weight, family, align, spacing)
            }
        }
        val r = m.measure(s, st, overflow = TextOverflow.Ellipsis, softWrap = !fit, maxLines = lines, constraints = c)
        val left = when (align) {
            TextAlign.Center -> x + (width - r.size.width) / 2
            TextAlign.End, TextAlign.Right -> x + width - r.size.width
            else -> x
        }
        // One layout; the edge and the fill are chosen at draw time (the measurer caches layouts,
        // so a separately measured stroke style could come back as the fill's).
        if (stroke > 0f) drawText(r, color = strokeColor, topLeft = Offset(left, y), drawStyle = Stroke(stroke, join = StrokeJoin.Round))
        drawText(r, color = color, topLeft = Offset(left, y), drawStyle = androidx.compose.ui.graphics.drawscope.Fill)
        return r.size.height.toFloat()
    }

    private fun DrawScope.logoAt(x: Float, y: Float, h: Float, color: Color, stroke: Float = 18f) {
        val s = h / 200f
        withTransform({ translate(x - 1 * s, y + 8 * s); scale(s, s, pivot = Offset.Zero) }) {
            drawPath(logo, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    /** The small "T TSUYOKU" mark at the bottom left (or centred). */
    private fun DrawScope.brand(color: Color, y: Float = size.height - pad() - 44f, center: Boolean = false) {
        val label = m.measure("TSUYOKU", style(34f, color, FontWeight.Bold, spacing = 6f))
        val total = 48f + 14f + label.size.width
        val x = if (center) (size.width - total) / 2 else pad()
        logoAt(x, y - 4f, 48f, color, 20f)
        drawText(label, topLeft = Offset(x + 62f, y + 2f))
    }

    /** A row of stats, label over value, spread across [width]. */
    private fun DrawScope.statsRow(stats: List<ShareStat>, x: Float, y: Float, width: Float, value: Color, label: Color, px: Float = 54f): Float {
        if (stats.isEmpty()) return 0f
        val n = stats.size.coerceAtMost(4)
        val cw = width / n
        var h = 0f
        stats.take(n).forEachIndexed { i, s ->
            val vh = text(s.value, x + i * cw, y, px, value, cw - 16f, fit = true)
            val lh = text(s.label, x + i * cw, y + vh + 4f, px * 0.48f, label, cw - 16f, weight = FontWeight.Medium, fit = true)
            h = max(h, vh + lh + 4f)
        }
        return h
    }

    /** The route fitted into [box], as screen points per segment. */
    private fun routePaths(card: ShareCard, box: Rect): List<List<Offset>> {
        val pts = card.route.flatten()
        if (pts.size < 2) return emptyList()
        val lat0 = pts.sumOf { it.first } / pts.size
        val kx = cos(lat0 * PI / 180)
        val xs = pts.map { it.second * kx }
        val ys = pts.map { -it.first }
        val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
        val spanX = (maxX - minX).coerceAtLeast(1e-9); val spanY = (maxY - minY).coerceAtLeast(1e-9)
        val k = min(box.width / spanX, box.height / spanY)
        val ox = box.left + (box.width - spanX * k) / 2
        val oy = box.top + (box.height - spanY * k) / 2
        // At most ~600 points per card: smooth enough, quick to draw.
        val step = max(1, pts.size / 600)
        return card.route.filter { it.size > 1 }.map { seg ->
            seg.filterIndexed { i, _ -> i % step == 0 || i == seg.lastIndex }.map {
                Offset((ox + (it.second * kx - minX) * k).toFloat(), (oy + (-it.first - minY) * k).toFloat())
            }
        }
    }

    private fun path(points: List<Offset>) = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }

    private fun DrawScope.medal(kind: BadgeKind, tier: BadgeTier, cx: Float, top: Float, w: Float) {
        withTransform({ translate(cx - w / 2, top) }) {
            drawMedal(kind, tier, earned = true, secret = false, sweep = 0.62f, logo = logo, unit = w / 100f)
        }
    }

    /** The title, unless it only repeats the unit under the big number ("PUSH-UPS" twice). */
    private fun ShareCard.extraTitle(): String? = title.takeIf { !it.equals(heroUnit, ignoreCase = true) }

    private fun stars(seed: Long, n: Int) = java.util.Random(seed).let { r -> List(n) { Triple(r.nextFloat(), r.nextFloat(), 0.3f + r.nextFloat() * 0.7f) } }

    // ---- 1. Neon route ---------------------------------------------------------------------

    private fun DrawScope.neon(card: ShareCard) {
        drawRect(CardColors.Night)
        val p = pad()
        // Bottom up: brand, stats, unit, number; the art takes what's left (works at 9:16 to 1:1).
        val brandY = size.height - p - 44f
        val statsY = brandY - 140f
        val unitY = statsY - 84f
        val heroPx = if (size.height > 1500) 200f else 160f
        val heroTop = unitY - heroPx * 1.05f
        val artTop = p + 150f
        val artBottom = heroTop - 30f
        val box = Rect(p + 30f, artTop, size.width - p - 30f, artBottom)
        val routes = routePaths(card, box)
        val glow = Brush.linearGradient(listOf(CardColors.Sky, CardColors.Mint), start = Offset(box.left, box.bottom), end = Offset(box.right, box.top))
        fun glowStroke(path: Path) {
            for ((w, a) in listOf(64f to 0.09f, 40f to 0.17f, 22f to 0.34f, 10f to 1f)) drawPath(path, glow, alpha = a, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (routes.isNotEmpty()) {
            routes.forEach { glowStroke(path(it)) }
            routes.first().first().let { drawCircle(CardColors.Sky, 16f, it); drawCircle(Color.White, 7f, it) }
            routes.last().last().let { drawCircle(CardColors.Mint, 20f, it, alpha = 0.35f); drawCircle(CardColors.Mint, 12f, it); drawCircle(Color.White, 5f, it) }
        } else if (card.badgeKind != null && card.badgeTier != null) {
            // Centred on the medal's disc (72/120 of the way down the medal).
            drawCircle(glow, box.minDimension * 0.36f, box.center + Offset(0f, box.minDimension * 0.084f), alpha = 0.12f)
            medal(card.badgeKind, card.badgeTier, box.center.x, box.center.y - box.minDimension * 0.42f, box.minDimension * 0.7f)
        } else {
            // No route: the looped T in neon.
            val h = box.minDimension * 0.8f
            val x = box.center.x - h / 2; val y = box.center.y - h / 2
            for ((w, a) in listOf(70f to 0.10f, 46f to 0.18f, 28f to 0.36f, 14f to 1f)) {
                val s = h / 200f
                withTransform({ translate(x, y); scale(s, s, pivot = Offset.Zero) }) { drawPath(logo, glow, alpha = a, style = Stroke(w / s * 0.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }
        }
        text(card.title.uppercase(), p, p, 40f, CardColors.Mint, spacing = 5f, fit = true)
        text(card.dateLine, p, p + 54f, 32f, Color.White.copy(alpha = 0.6f), weight = FontWeight.Medium, fit = true)
        text(card.hero, p, heroTop, heroPx, Color.White, fit = true)
        text(card.heroUnit, p, unitY, 56f, CardColors.Sky, weight = FontWeight.SemiBold, fit = true)
        statsRow(card.stats, p, statsY, size.width - 2 * p, Color.White, Color.White.copy(alpha = 0.55f), 50f)
        brand(Color.White.copy(alpha = 0.8f), y = brandY)
    }

    // ---- 2. Sky ------------------------------------------------------------------------------

    private fun DrawScope.sky(card: ShareCard) {
        val zone = runCatching { ZoneId.of(card.zone) }.getOrDefault(ZoneId.systemDefault())
        val (lat, lon) = if (card.lat != null && card.lon != null) card.lat to card.lon else Solar.guess(card.atMs, zone)
        val alt = Solar.altitude(card.atMs, lat, lon)
        val frac = Solar.dayFraction(card.atMs, lat, lon, zone)
        val up = alt > Solar.HORIZON
        val dusk = alt in -8.0..10.0
        val top = when { up && !dusk -> Color(0xFF2E6BFF); dusk -> Color(0xFF2A2C8F); else -> Color(0xFF07062A) }
        val mid = when { up && !dusk -> Color(0xFF6FA8FF); dusk -> Color(0xFFE97B7B); else -> Color(0xFF16135A) }
        val bottom = when { up && !dusk -> Color(0xFFBFE0FF); dusk -> Color(0xFFFFC27A); else -> Color(0xFF2F27E0) }
        val p = pad()
        val brandY = size.height - p - 44f
        val showStats = size.height > 1200
        val statsY = brandY - 140f
        val unitY = (if (showStats) statsY else brandY) - 84f
        val heroPx = if (size.height > 1500) 190f else 150f
        val heroTop = unitY - heroPx * 1.05f
        val horizon = heroTop - 50f
        drawRect(Brush.verticalGradient(0f to top, 0.75f to mid, 1f to bottom, endY = horizon))
        if (!up || dusk) stars(card.atMs / 86_400_000L, 70).forEach { (x, y, a) ->
            drawCircle(Color.White, 2f + a * 2.5f, Offset(x * size.width, y * horizon * 0.85f), alpha = a * if (up) 0.35f else 0.9f)
        }
        // The arc the sun takes from sunrise (left) to sunset (right).
        // Kept below the title and date so the sun never sits on the words.
        val cx = size.width / 2; val r = min(size.width * 0.40f, horizon - (p + 100f) - 90f)
        drawArc(Color.White.copy(alpha = 0.35f), 180f, 180f, false, Offset(cx - r, horizon - r), Size(2 * r, 2 * r), style = Stroke(4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 16f))))
        val bodyAt = { f: Double -> val a = PI * (1 - f.coerceIn(0.0, 1.0)); Offset((cx + r * cos(a)).toFloat(), (horizon - r * sin(a)).toFloat()) }
        val words: String
        if (up) {
            val c = bodyAt(frac)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE27A).copy(alpha = 0.55f), Color.Transparent), c, 190f), 190f, c)
            drawCircle(Color(0xFFFFB443), 60f, c)
            drawCircle(Color(0xFFFFE27A), 46f, c)
            words = "Sun ${alt.roundToInt()}° up"
        } else {
            // The moon: it rises about (age x 24 h) after the sun, so shift the sun's day by that.
            val age = Solar.moonAge(card.atMs)
            val lit = Solar.moonLit(card.atMs)
            val local = Instant.ofEpochMilli(card.atMs).atZone(zone)
            fun hourOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour + it.minute / 60.0 }
            val rs = Solar.riseSet(card.atMs, lat, lon, zone)
            val riseH = rs?.let { hourOf(it.first) } ?: 6.0
            val setH = rs?.let { hourOf(it.second) } ?: 18.0
            val moonH = ((local.hour + local.minute / 60.0 - age * 24) % 24 + 24) % 24
            val moonUp = moonH in riseH..setH
            if (moonUp) {
                val c = bodyAt((moonH - riseH) / (setH - riseH))
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.25f), Color.Transparent), c, 160f), 160f, c)
                drawCircle(Color(0xFF3A3870), 50f, c)
                moonPhase(c, 50f, age)
            }
            words = if (moonUp) "Moon ${(lit * 100).roundToInt()}% lit" else "Night, moon below the horizon"
        }
        // Ground: the app's blue, with the numbers.
        drawRect(Brush.verticalGradient(listOf(CardColors.Royal, CardColors.Ink), startY = horizon, endY = size.height), Offset(0f, horizon), Size(size.width, size.height - horizon))
        drawLine(Color.White.copy(alpha = 0.5f), Offset(0f, horizon), Offset(size.width, horizon), 3f)
        text(card.title.uppercase(), p, p, 40f, Color.White, spacing = 5f, fit = true)
        text("${card.dateLine} · $words", p, p + 54f, 32f, Color.White.copy(alpha = 0.8f), weight = FontWeight.Medium, fit = true)
        text(card.hero, p, heroTop, heroPx, Color.White, fit = true)
        text(card.heroUnit, p, unitY, 52f, CardColors.Lime, weight = FontWeight.SemiBold, fit = true)
        if (showStats) statsRow(card.stats, p, statsY, size.width - 2 * p, Color.White, Color.White.copy(alpha = 0.6f), 48f)
        brand(Color.White.copy(alpha = 0.85f), y = brandY)
    }

    /**
     * The lit part of the moon (as seen from the north): a half disc on the lit side closed by the
     * terminator, an ellipse whose half-width is r x cos(phase angle). Waxing is lit on the right.
     */
    private fun DrawScope.moonPhase(c: Offset, r: Float, age: Double) {
        val k = cos(2 * PI * age).toFloat()
        val waxing = age < 0.5
        val lit = Path().apply {
            arcTo(Rect(c, r), if (waxing) -90f else 90f, 180f, true)
            val steps = 48
            for (i in 0..steps) {
                // Back along the terminator: bottom to top when waxing, top to bottom when waning.
                val phi = if (waxing) PI / 2 - PI * i / steps else -PI / 2 + PI * i / steps
                val x = c.x + (if (waxing) 1f else -1f) * r * k * cos(phi).toFloat()
                lineTo(x, c.y + r * sin(phi).toFloat())
            }
            close()
        }
        drawPath(lit, Color(0xFFF4F1DA))
    }

    // ---- 3. Water ----------------------------------------------------------------------------

    private fun DrawScope.water(card: ShareCard) {
        drawRect(Brush.verticalGradient(0f to CardColors.RoyalTop, 0.45f to CardColors.Royal, 1f to CardColors.RoyalBottom))
        val p = pad()
        val bh = size.height * if (size.height > 1500) 0.46f else 0.5f
        val bw = bh * 0.42f
        val bx = size.width - p - bw - 10f
        val by = if (size.height > 1500) size.height * 0.24f else p + 40f
        val neck = bw * 0.42f
        val body = Path().apply {
            val nx = bx + (bw - neck) / 2
            moveTo(nx, by); lineTo(nx + neck, by)
            lineTo(nx + neck, by + bh * 0.12f)
            cubicTo(nx + neck, by + bh * 0.2f, bx + bw, by + bh * 0.2f, bx + bw, by + bh * 0.3f)
            lineTo(bx + bw, by + bh - 40f); quadraticTo(bx + bw, by + bh, bx + bw - 40f, by + bh)
            lineTo(bx + 40f, by + bh); quadraticTo(bx, by + bh, bx, by + bh - 40f)
            lineTo(bx, by + bh * 0.3f)
            cubicTo(bx, by + bh * 0.2f, nx, by + bh * 0.2f, nx, by + bh * 0.12f)
            close()
        }
        drawRect(Color(0xFFCCD2E8), Offset(bx + (bw - neck) / 2 - 6f, by - 46f), Size(neck + 12f, 50f))
        clipPath(body) {
            drawRect(Color.White.copy(alpha = 0.10f))
            val level = by + bh - (bh * 0.86f) * card.fill
            val wave = Path().apply {
                moveTo(bx - 10f, level)
                var x = bx - 10f
                while (x <= bx + bw + 10f) { lineTo(x, level + 10f * sin((x - bx) / bw * 2 * PI).toFloat()); x += 8f }
                lineTo(bx + bw + 10f, by + bh + 10f); lineTo(bx - 10f, by + bh + 10f); close()
            }
            drawPath(wave, Brush.verticalGradient(listOf(Color(0xFF5B57FF), Color(0xFF241DB0)), startY = level, endY = by + bh))
            stars(card.atMs, 14).forEach { (x, y, a) ->
                val yy = level + 30f + y * (by + bh - level - 40f)
                if (yy < by + bh - 20f) drawCircle(Color.White.copy(alpha = 0.5f), 4f + 6f * a, Offset(bx + 20f + x * (bw - 40f), yy), style = Stroke(2.5f))
            }
        }
        drawPath(body, Color.White.copy(alpha = 0.7f), style = Stroke(5f))
        logoAt(bx + bw / 2 - bw * 0.22f, by + bh * 0.36f, bw * 0.44f, Color.White.copy(alpha = 0.9f), 16f)
        val tw = bx - p - 30f
        text(card.title.uppercase(), p, p, 40f, Color.White, tw, spacing = 4f, fit = true)
        text(card.dateLine, p, p + 54f, 30f, Color.White.copy(alpha = 0.7f), tw, weight = FontWeight.Medium, maxLines = 2)
        var y = by + bh * 0.35f
        y += text("${(card.fill * 100).roundToInt()}%", p, y, 170f, CardColors.Lime, tw, fit = true)
        y += text(card.fillLabel, p, y, 40f, Color.White, tw, weight = FontWeight.SemiBold, maxLines = 3) + 30f
        y += text(card.hero, p, y, 96f, Color.White, tw, fit = true)
        text(card.heroUnit, p, y, 40f, Color.White.copy(alpha = 0.75f), tw, weight = FontWeight.Medium, fit = true)
        if (size.height > 1200) statsRow(card.stats.take(3), p, by + bh + 60f, size.width - 2 * p, Color.White, Color.White.copy(alpha = 0.6f), 48f)
        brand(Color.White.copy(alpha = 0.85f))
    }

    // ---- 4. Block tower ----------------------------------------------------------------------

    private fun DrawScope.blocks(card: ShareCard) {
        drawRect(Brush.verticalGradient(0f to CardColors.RoyalTop, 0.45f to CardColors.Royal, 1f to CardColors.RoyalBottom))
        val p = pad()
        text(card.title.uppercase(), p, p, 40f, Color.White, spacing = 4f, fit = true)
        text(card.dateLine, p, p + 54f, 30f, Color.White.copy(alpha = 0.7f), weight = FontWeight.Medium, fit = true)
        var y = p + 110f
        y += text(card.hero, p, y, 170f, Color.White, fit = true)
        text(card.heroUnit, p, y - 6f, 48f, CardColors.Lime, weight = FontWeight.SemiBold, fit = true)
        val top = y + 90f
        val bottom = size.height - p - 130f
        val n = card.blocks.coerceAtLeast(0)
        val cols = when { n <= 8 -> 4; n <= 24 -> 6; n <= 40 -> 8; else -> 10 }
        val rowsMax = ((n + cols - 1) / cols).coerceAtLeast(1)
        val gap = 12f
        val cell = min((size.width - 2 * p - gap * (cols - 1)) / cols, (bottom - top - gap * (rowsMax - 1)) / rowsMax).coerceAtMost(130f)
        val towerW = cols * cell + (cols - 1) * gap
        val x0 = (size.width - towerW) / 2
        // Empty ground line, then the blocks stacked from the bottom, a lighter top face on each.
        drawRoundRect(Color.White.copy(alpha = 0.15f), Offset(x0 - 20f, bottom + 14f), Size(towerW + 40f, 8f), CornerRadius(4f))
        for (i in 0 until n) {
            val row = i / cols; val col = i % cols
            val x = x0 + col * (cell + gap)
            val yy = bottom - (row + 1) * cell - row * gap
            drawRoundRect(Color(0xFF9CC21F), Offset(x, yy + 6f), Size(cell, cell), CornerRadius(cell * 0.18f))
            drawRoundRect(CardColors.Lime, Offset(x, yy), Size(cell, cell - 6f), CornerRadius(cell * 0.18f))
            drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x + cell * 0.14f, yy + cell * 0.12f), Size(cell * 0.4f, cell * 0.1f), CornerRadius(cell * 0.05f))
        }
        if (n == 0) text("Nothing yet", p, (top + bottom) / 2, 48f, Color.White.copy(alpha = 0.6f), align = TextAlign.Center)
        text(card.blockLabel, p, bottom + 40f, 30f, Color.White.copy(alpha = 0.7f), weight = FontWeight.Medium, align = TextAlign.End)
        brand(Color.White.copy(alpha = 0.85f), y = bottom + 34f)
    }

    // ---- 5. Switch ---------------------------------------------------------------------------

    private fun DrawScope.switch(card: ShareCard) {
        drawRect(Brush.verticalGradient(0f to Color(0xFF3B86FF), 0.6f to Color(0xFF7DB4FF), 1f to Color(0xFFFFD9A8)))
        val p = pad()
        val tall = size.height > 1500
        val tw = size.width * if (size.height > 1200) 0.74f else 0.62f
        val th = tw * 0.46f
        val tx = (size.width - tw) / 2; val ty = if (tall) size.height * 0.16f else p + 30f
        // The track, glowing, switched ON: the knob carries the looped T.
        drawRoundRect(Color(0xFFBFE8FF).copy(alpha = 0.6f), Offset(tx - 18f, ty - 18f), Size(tw + 36f, th + 36f), CornerRadius((th + 36f) / 2))
        drawRoundRect(CardColors.Lime, Offset(tx, ty), Size(tw, th), CornerRadius(th / 2))
        drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(tx + th * 0.3f, ty + th * 0.14f), Size(tw * 0.42f, th * 0.12f), CornerRadius(th * 0.06f))
        val kr = th * 0.4f
        val kc = Offset(tx + tw - th / 2, ty + th / 2)
        drawCircle(Color.Black.copy(alpha = 0.12f), kr, kc + Offset(0f, 10f))
        drawCircle(Color.White, kr, kc)
        logoAt(kc.x - kr * 0.62f, kc.y - kr * 0.66f, kr * 1.24f, CardColors.Royal, 22f)
        text("ON", tx + th * 0.36f, ty + th / 2 - th * 0.3f, th * 0.5f, CardColors.Ink, tw * 0.4f)
        // Bottom up: brand, date, then the words fill the space under the switch (stats only if they fit).
        val brandY = size.height - p - 44f
        val dateY = brandY - 64f
        val heroPx = if (tall) 200f else 150f
        val title = card.extraTitle()
        val block = (if (title != null) 70f else 0f) + heroPx * 1.05f + 70f
        val room = dateY - (ty + th + 40f)
        val withStats = room > block + 150f
        var y = ty + th + 40f + (room - block - (if (withStats) 150f else 0f)) / 2
        title?.let { text(it.uppercase(), p, y, 40f, CardColors.Ink, align = TextAlign.Center, spacing = 5f, fit = true); y += 70f }
        y += text(card.hero, p, y, heroPx, Color.White, align = TextAlign.Center, fit = true)
        y += text(card.heroUnit, p, y - 8f, 54f, CardColors.Ink, align = TextAlign.Center, weight = FontWeight.SemiBold, fit = true) + 20f
        if (withStats) statsRow(card.stats, p + 40f, y, size.width - 2 * p - 80f, CardColors.Ink, CardColors.Ink.copy(alpha = 0.6f), 46f)
        text(card.dateLine, p, dateY, 30f, CardColors.Ink.copy(alpha = 0.7f), weight = FontWeight.Medium, align = TextAlign.Center, fit = true)
        brand(CardColors.Ink, y = brandY, center = true)
    }

    // ---- 6. Big type poster ------------------------------------------------------------------

    private fun DrawScope.poster(card: ShareCard) {
        drawRect(CardColors.Lime)
        val p = pad()
        val w = size.width - 2 * p
        val title = card.extraTitle()
        text((title ?: card.dateLine).uppercase(), p, p, 52f, CardColors.Ink, spacing = 3f, fit = true)
        drawLine(CardColors.Ink, Offset(p, p + 80f), Offset(size.width - p, p + 80f), 6f)
        val brandY = size.height - p - 44f
        val dateY = brandY - 66f
        val heroPx = if (size.height > 1500) 560f else if (size.height > 1200) 420f else 330f
        var y = p + 110f
        y += text(card.hero, p - 12f, y, heroPx, CardColors.Ink, w + 24f, fit = true, maxLines = 1) - heroPx * 0.08f
        y += text(card.heroUnit.uppercase(), p, y, if (size.height > 1200) 110f else 80f, CardColors.Royal, fit = true, spacing = 2f) + 24f
        drawLine(CardColors.Ink, Offset(p, y), Offset(size.width - p, y), 6f)
        y += 28f
        // As many rows of two stats as fit above the date.
        val bottom = if (title != null) dateY - 20f else brandY - 20f
        card.stats.take(4).chunked(2).forEach { row ->
            if (y + 120f > bottom) return@forEach
            row.forEachIndexed { i, s ->
                val x = p + i * w / 2
                val vh = text(s.value, x, y, 70f, CardColors.Ink, w / 2 - 20f, fit = true)
                text(s.label.uppercase(), x, y + vh, 28f, CardColors.Ink.copy(alpha = 0.65f), w / 2 - 20f, weight = FontWeight.SemiBold, fit = true, spacing = 2f)
            }
            y += 130f
        }
        if (title != null) text(card.dateLine.uppercase(), p, dateY, 30f, CardColors.Ink, weight = FontWeight.SemiBold, fit = true, spacing = 2f)
        brand(CardColors.Ink, y = brandY)
    }

    // ---- 7. Receipt --------------------------------------------------------------------------

    private fun DrawScope.receipt(card: ShareCard) {
        drawRect(Brush.verticalGradient(listOf(CardColors.Royal, CardColors.Ink)))
        val mono = FontFamily.Monospace
        val pw = size.width * 0.78f
        val px = (size.width - pw) / 2
        val lines = card.lines.take(if (size.height > 1500) 12 else if (size.height > 1200) 8 else 6)
        val rowH = 54f
        val ph = 330f + lines.size * rowH + 300f
        val py = ((size.height - ph) / 2).coerceAtLeast(40f)
        val paper = Path().apply {
            moveTo(px, py); lineTo(px + pw, py); lineTo(px + pw, py + ph)
            val teeth = 18; val tw = pw / teeth
            for (i in 0 until teeth) { lineTo(px + pw - (i + 0.5f) * tw, py + ph - 22f); lineTo(px + pw - (i + 1) * tw, py + ph) }
            close()
        }
        withTransform({ rotate(-2f, Offset(size.width / 2, size.height / 2)) }) {
            drawPath(paper, Color.Black.copy(alpha = 0.25f))
            withTransform({ translate(0f, -10f) }) {
                drawPath(paper, CardColors.Paper)
                val ink = CardColors.Ink
                val ix = px + 50f; val iw = pw - 100f
                logoAt(px + pw / 2 - 40f, py + 40f, 80f, ink, 16f)
                var y = py + 140f
                text("TSUYOKU", ix, y, 40f, ink, iw, family = mono, align = TextAlign.Center, spacing = 8f); y += 56f
                text(card.dateLine.uppercase(), ix, y, 24f, ink.copy(alpha = 0.7f), iw, family = mono, weight = FontWeight.Normal, align = TextAlign.Center, fit = true); y += 50f
                dashed(ix, y, iw); y += 26f
                lines.forEach { l ->
                    text(l.label, ix, y, 28f, ink, iw * 0.62f, family = mono, weight = FontWeight.Normal, fit = true)
                    text(l.value, ix + iw * 0.5f, y, 28f, ink, iw * 0.5f, family = mono, align = TextAlign.End, fit = true)
                    y += rowH
                }
                dashed(ix, y, iw); y += 26f
                text(card.title.uppercase(), ix, y, 30f, ink, iw * 0.5f, family = mono, fit = true)
                text("${card.hero} ${card.heroUnit}".uppercase(), ix + iw * 0.4f, y, 30f, ink, iw * 0.6f, family = mono, align = TextAlign.End, fit = true); y += 70f
                text("PAID IN EFFORT", ix, y, 26f, ink.copy(alpha = 0.7f), iw, family = mono, weight = FontWeight.Normal, align = TextAlign.Center, spacing = 4f); y += 54f
                // A barcode from the moment it happened.
                val digits = (card.atMs / 1000).toString()
                val bars = digits.flatMap { d -> List(3) { k -> 1 + (d.digitToInt() + k) % 3 } }
                val unit = (iw - 80f) / (bars.sum() + bars.size)
                var bx = ix + 40f
                bars.forEach { b -> drawRect(ink, Offset(bx, y), Size(unit * b, 70f)); bx += unit * (b + 1) }
            }
        }
    }

    private fun DrawScope.dashed(x: Float, y: Float, w: Float) =
        drawLine(CardColors.Ink.copy(alpha = 0.5f), Offset(x, y), Offset(x + w, y), 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))

    // ---- 8. Athlete trading card -------------------------------------------------------------

    private fun DrawScope.trading(card: ShareCard) {
        drawRect(CardColors.Ink)
        val cw = min(size.width * 0.84f, (size.height - 120f) / 1.4f)
        val ch = cw * 1.4f
        val cx = (size.width - cw) / 2; val cy = (size.height - ch) / 2
        val gold = Brush.linearGradient(listOf(Color(0xFFFFE98F), Color(0xFFC7951A), Color(0xFFFFE98F), Color(0xFFB07A10)), start = Offset(cx, cy), end = Offset(cx + cw, cy + ch))
        drawRoundRect(gold, Offset(cx, cy), Size(cw, ch), CornerRadius(cw * 0.06f))
        val inset = cw * 0.035f
        val ix = cx + inset; val iy = cy + inset; val iw = cw - 2 * inset; val ih = ch - 2 * inset
        drawRoundRect(Brush.verticalGradient(listOf(CardColors.RoyalTop, CardColors.RoyalBottom), startY = iy, endY = iy + ih), Offset(ix, iy), Size(iw, ih), CornerRadius(cw * 0.045f))
        val s = cw / 900f
        // Header: the kind and the set number.
        text(card.title.uppercase(), ix + 36f * s, iy + 30f * s, 46f * s, Color.White, iw * 0.66f, fit = true)
        val dayNo = Instant.ofEpochMilli(card.atMs).atZone(ZoneId.systemDefault()).dayOfYear
        text("#%03d".format(dayNo), ix + iw * 0.66f, iy + 34f * s, 40f * s, CardColors.Lime, iw * 0.34f - 36f * s, align = TextAlign.End, fit = true)
        // The art window.
        val ax = ix + 36f * s; val ay = iy + 110f * s; val aw = iw - 72f * s; val ah = ih * 0.46f
        drawRoundRect(Brush.radialGradient(listOf(Color(0xFF5B57FF), CardColors.Ink), Offset(ax + aw / 2, ay + ah * 0.45f), aw * 0.7f), Offset(ax, ay), Size(aw, ah), CornerRadius(24f * s))
        clipRect(ax, ay, ax + aw, ay + ah) {
            for (i in 0 until 12) {
                val a = i / 12.0 * 2 * PI
                drawLine(Color.White.copy(alpha = 0.06f), Offset(ax + aw / 2, ay + ah / 2), Offset((ax + aw / 2 + cos(a) * aw).toFloat(), (ay + ah / 2 + sin(a) * aw).toFloat()), 30f * s)
            }
            val routes = routePaths(card, Rect(ax + 60f * s, ay + 50f * s, ax + aw - 60f * s, ay + ah - 50f * s))
            when {
                routes.isNotEmpty() -> routes.forEach { val pth = path(it); drawPath(pth, CardColors.Lime.copy(alpha = 0.35f), style = Stroke(26f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(pth, CardColors.Lime, style = Stroke(10f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                card.badgeKind != null && card.badgeTier != null -> medal(card.badgeKind, card.badgeTier, ax + aw / 2, ay + ah * 0.08f, ah * 0.7f)
                else -> logoAt(ax + aw / 2 - ah * 0.33f, ay + ah * 0.16f, ah * 0.66f, CardColors.Lime, 18f)
            }
        }
        drawRoundRect(Color.White.copy(alpha = 0.4f), Offset(ax, ay), Size(aw, ah), CornerRadius(24f * s), style = Stroke(3f * s))
        // Name plate: the big number.
        var y = ay + ah + 26f * s
        drawRoundRect(CardColors.Lime, Offset(ax, y), Size(aw, 120f * s), CornerRadius(18f * s))
        text("${card.hero} ${card.heroUnit}", ax + 24f * s, y + 22f * s, 70f * s, CardColors.Ink, aw - 48f * s, align = TextAlign.Center, fit = true)
        y += 150f * s
        // Ratings: lifetime totals, three boxes.
        val rw = (aw - 2 * 20f * s) / 3
        card.ratings.take(3).forEachIndexed { i, r ->
            val rx = ax + i * (rw + 20f * s)
            drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(rx, y), Size(rw, 130f * s), CornerRadius(16f * s))
            text(r.value, rx + 10f * s, y + 18f * s, 52f * s, Color.White, rw - 20f * s, align = TextAlign.Center, fit = true)
            text(r.label, rx + 10f * s, y + 84f * s, 22f * s, CardColors.Lime, rw - 20f * s, align = TextAlign.Center, weight = FontWeight.SemiBold, fit = true, spacing = 2f)
        }
        y += 160f * s
        text(card.dateLine, ax, y, 28f * s, Color.White.copy(alpha = 0.75f), aw, weight = FontWeight.Medium, align = TextAlign.Center, fit = true)
        text("TSUYOKU ATHLETE", ax, iy + ih - 60f * s, 26f * s, Color.White.copy(alpha = 0.7f), aw, align = TextAlign.Center, spacing = 6f, fit = true)
    }

    // ---- 9. My photo ---------------------------------------------------------------------------

    private fun DrawScope.photo(card: ShareCard, img: ImageBitmap?) {
        if (img != null) {
            // Centre-crop the photo to the card.
            val k = max(size.width / img.width, size.height / img.height)
            val sw = (size.width / k).roundToInt(); val sh = (size.height / k).roundToInt()
            drawImage(img, srcOffset = IntOffset((img.width - sw) / 2, (img.height - sh) / 2), srcSize = IntSize(sw, sh), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
        } else {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3A3870), CardColors.Ink)))
            text("Pick a photo", 0f, size.height * 0.32f, 54f, Color.White.copy(alpha = 0.8f), size.width, align = TextAlign.Center)
            text("It's only used for this image.", 0f, size.height * 0.32f + 70f, 32f, Color.White.copy(alpha = 0.55f), size.width, weight = FontWeight.Medium, align = TextAlign.Center)
        }
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), endY = size.height * 0.2f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)), startY = size.height * 0.5f))
        val p = pad()
        text(card.title.uppercase(), p, p, 40f, Color.White, spacing = 5f, fit = true)
        text(card.dateLine, p, p + 54f, 30f, Color.White.copy(alpha = 0.8f), weight = FontWeight.Medium, fit = true)
        // Small route in the corner, if there is one.
        val routes = routePaths(card, Rect(size.width - p - 200f, p, size.width - p, p + 200f))
        routes.forEach { val pth = path(it); drawPath(pth, Color.Black.copy(alpha = 0.4f), style = Stroke(16f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(pth, CardColors.Lime, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        // Laid out from the bottom up so nothing collides at 1:1: brand, stats, unit, number.
        val brandY = size.height - p - 44f
        val statsY = brandY - 150f
        val unitY = statsY - 84f
        val heroPx = if (size.height > 1500) 190f else 150f
        text(card.hero, p, unitY - heroPx * 1.05f, heroPx, Color.White, fit = true)
        text(card.heroUnit, p, unitY, 52f, CardColors.Lime, weight = FontWeight.SemiBold, fit = true)
        statsRow(card.stats.take(3), p, statsY, size.width - 2 * p, Color.White, Color.White.copy(alpha = 0.7f), 46f)
        brand(Color.White, y = brandY)
    }

    // ---- 10. Transparent sticker ---------------------------------------------------------------

    /**
     * Item 18, the hidden retro card: drawn small on a 72-pixel-wide grid and scaled up with no
     * smoothing, so every number, the logo and Tsuyo come out as chunky pixels.
     */
    private fun DrawScope.retro(card: ShareCard) {
        val cols = 72
        val rows = (cols * size.height / size.width).toInt().coerceAtLeast(1)
        val img = androidx.compose.ui.graphics.ImageBitmap(cols, rows)
        val small = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
        val d1 = androidx.compose.ui.unit.Density(1f)
        small.draw(d1, layoutDirection, androidx.compose.ui.graphics.Canvas(img), Size(cols.toFloat(), rows.toFloat())) {
            // Stepped sky bands, like an old console.
            val bands = listOf(Color(0xFF12103A), Color(0xFF1C168F), Color(0xFF2A1FC9), Color(0xFF2F27E0), Color(0xFF4A45F5))
            bands.forEachIndexed { i, c -> drawRect(c, Offset(0f, rows * i / bands.size.toFloat()), Size(cols.toFloat(), rows / bands.size.toFloat() + 1f)) }
            // Pixel stars.
            listOf(5 to 4, 18 to 9, 60 to 6, 44 to 3, 66 to 14, 9 to 16).forEach { (x, y) -> drawRect(Color.White, Offset(x.toFloat(), y.toFloat()), Size(1f, 1f)) }
            // Tsuyo, 30 px wide, on a lime ground line.
            val tw = 30f
            withTransform({ translate(cols / 2f - tw / 2f, rows * 0.16f) }) {
                val old = drawContext.size
                drawContext.size = Size(tw, tw * com.tsuyoku.ui.components.TsuyoArt.VIEW_H / com.tsuyoku.ui.components.TsuyoArt.VIEW_W)
                drawTsuyo(com.tsuyoku.ui.components.TsuyoMood.CHEERING)
                drawContext.size = old
            }
            drawRect(CardColors.Lime, Offset(6f, rows * 0.16f + 20f), Size(cols - 12f, 1f))
            fun line(t: String, y: Float, px: Float, c: Color) {
                val l = m.measure(t, TextStyle(color = c, fontSize = px.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace), density = d1)
                val sc = min(1f, (cols - 4f) / l.size.width)
                withTransform({ translate((cols - l.size.width * sc) / 2f, y); scale(sc, sc, Offset.Zero) }) { drawText(l) }
            }
            line(card.hero, rows * 0.42f, 18f, Color.White)
            line(card.heroUnit.uppercase(), rows * 0.42f + 19f, 7f, CardColors.Lime)
            line(card.title.uppercase(), rows * 0.42f + 29f, 6f, Color.White)
            card.stats.take(2).forEachIndexed { i, st -> line("${st.label.uppercase()} ${st.value}", rows * 0.42f + 39f + i * 8f, 5.5f, Color(0xFFD5D6FF)) }
            line(card.dateLine, rows - 18f, 5f, Color(0xFFD5D6FF))
            line("TSUYOKU", rows - 10f, 6f, CardColors.Lime)
        }
        drawImage(img, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
    }

    private fun DrawScope.sticker(card: ShareCard) {
        // Nothing behind: the PNG keeps its transparency. White with a dark edge reads on any photo.
        val edge = CardColors.Ink.copy(alpha = 0.85f)
        val p = pad()
        // Bottom up: brand, date, title, unit, number; the art fills the space above.
        val brandY = size.height - p - 60f
        val dateY = brandY - 60f
        val title = card.extraTitle()
        val titleY = dateY - 30f - (if (title != null) 60f else 0f)
        val unitY = titleY - 86f
        val heroPx = if (size.height > 1500) 220f else 170f
        val heroTop = unitY - heroPx * 1.05f
        val box = Rect(p + 60f, p + 20f, size.width - p - 60f, heroTop - 40f)
        val routes = routePaths(card, box)
        if (routes.isNotEmpty()) routes.forEach {
            val pth = path(it)
            drawPath(pth, edge, style = Stroke(34f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(pth, Color.White, style = Stroke(18f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else if (card.badgeKind != null && card.badgeTier != null) {
            val mw = min(box.width, box.height / 1.2f) * 0.9f
            medal(card.badgeKind, card.badgeTier, box.center.x, box.center.y - mw * 0.6f, mw)
        } else {
            val h = min(box.width, box.height) * 0.85f
            logoAt(box.center.x - h / 2, box.center.y - h / 2, h, edge, 30f)
            logoAt(box.center.x - h / 2, box.center.y - h / 2, h, Color.White, 18f)
        }
        text(card.hero, p, heroTop, heroPx, Color.White, align = TextAlign.Center, fit = true, stroke = 16f, strokeColor = edge)
        text(card.heroUnit.uppercase(), p, unitY, 64f, CardColors.Lime, align = TextAlign.Center, fit = true, stroke = 7f, strokeColor = edge, spacing = 4f)
        title?.let { text(it.uppercase(), p, titleY, 44f, Color.White, align = TextAlign.Center, fit = true, stroke = 6f, strokeColor = edge, spacing = 5f) }
        text(card.dateLine, p, dateY, 34f, Color.White, align = TextAlign.Center, fit = true, stroke = 5f, strokeColor = edge, weight = FontWeight.SemiBold)
        text("TSUYOKU", p, brandY, 36f, Color.White, align = TextAlign.Center, spacing = 8f, stroke = 5f, strokeColor = edge)
    }
}
