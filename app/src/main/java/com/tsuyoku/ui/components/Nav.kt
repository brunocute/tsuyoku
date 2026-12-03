package com.tsuyoku.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.tsuSpring

/** The four tabs, in nav order. Tabs to the right of the current one slide in from the right. */
enum class AppTab(val label: String, val icon: String) {
    HOME("Home", "M4 11L12 4L20 11V20H14V15H10V20H4Z"),
    WORKOUT("Workout", "M3 10V14M6.5 7V17M6.5 12H17.5M17.5 7V17M21 10V14"),
    STEPS(
        "Steps",
        "M8 3C10.5 3 11 6 10.5 8.5C10 11 10 12 8 12C6 12 5.5 10 5.5 8C5.5 5 6 3 8 3ZM6 15.5H9.5V17A1.75 1.75 0 0 1 6 17Z" +
            "M16 8C18 8 18.5 10 18.5 13C18.5 15 18 17 16 17C14 17 14 16 13.5 13.5C13 11 13.5 8 16 8ZM14.5 20H18V21A1.75 1.75 0 0 1 14.5 21Z",
    ),
    WATER("Water", "M12 3C12 3 5.5 10.5 5.5 15A6.5 6.5 0 0 0 18.5 15C18.5 10.5 12 3 12 3Z"),
}

/** A 24-unit outline icon from an SVG path, stroked at 2.2 like the mockups. */
@Composable
fun LineIcon(path: String, color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val p = remember(path) { LogoPaths.path(path) }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(p, color, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Icon paths from the v2 mockups (24-unit, stroked). */
object IconPaths {
    /** Two sliders (Home.dc.html settings button). Circles drawn as arcs so one path holds it all. */
    const val SETTINGS = "M4 7H12.5M17.5 7H20M4 17H6.5M11.5 17H20" +
        "M17.5 7A2.5 2.5 0 1 1 12.5 7A2.5 2.5 0 1 1 17.5 7Z" +
        "M11.5 17A2.5 2.5 0 1 1 6.5 17A2.5 2.5 0 1 1 11.5 17Z"
    const val CLOSE = "M6 6L18 18M18 6L6 18"
    const val BACK = "M15 5L8 12L15 19"
}

/** A 44 dp round glass button holding a line icon (settings on Home, close on Settings). */
@Composable
fun RoundIconButton(path: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, dark: Boolean = false) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier
            .size(44.dp)
            .pressScale(interaction)
            .then(if (dark) Modifier.background(TsuyokuColors.Ink, androidx.compose.foundation.shape.CircleShape) else Modifier.glass(androidx.compose.foundation.shape.CircleShape))
            .clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { LineIcon(path, TsuyokuColors.White, size = 20.dp) }
}

/** Space the floating nav takes at the bottom of a tab: 68 dp bar, 16 dp margin, a little air. */
val NavClearance = 96.dp

/**
 * The floating ink nav: the selected tab is a lime pill with icon and label whose width grows
 * from weight 1 to 1.9 on a spring; the others show just their icon.
 */
@Composable
fun TabBar(current: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(TsuyokuColors.Ink, Corners.Nav)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (tab in AppTab.entries) TabButton(tab, tab == current) { onSelect(tab) }
    }
}

@Composable
private fun RowScope.TabButton(tab: AppTab, on: Boolean, onClick: () -> Unit) {
    val grow by animateFloatAsState(if (on) 1.9f else 1f, tsuSpring(), label = "tabGrow")
    val bg by animateColorAsState(if (on) TsuyokuColors.Lime else Color.Transparent, tween(300), label = "tabBg")
    val fg by animateColorAsState(if (on) TsuyokuColors.Ink else TsuyokuColors.White, tween(300), label = "tabFg")
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .weight(grow)
            .height(52.dp)
            .pressScale(interaction)
            .clip(Corners.NavPill)
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = tab.label; selected = on },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(tab.icon, fg)
        AnimatedVisibility(on, enter = fadeIn(tween(400, 100)), exit = fadeOut(tween(150))) {
            Row {
                Spacer(Modifier.width(8.dp))
                Text(tab.label, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1, overflow = TextOverflow.Clip)
            }
        }
    }
}

/**
 * Screen header, 44 dp: (back arrow,) the animated logo mark and the screen title, with an
 * optional control on the right.
 */
@Composable
fun TsuHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TsuyokuColors.White)
            }
            Spacer(Modifier.width(2.dp))
        }
        LogoMark()
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, maxLines = 1, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A small glass pill for the header's right side (streak, percent of goal). */
@Composable
fun HeaderChip(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier
            .height(if (onClick != null) 44.dp else 36.dp)
            .padding(vertical = if (onClick != null) 4.dp else 0.dp)
            .glass(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = TsuyokuColors.White) }
}


/**
 * Layout shared by the four tabs: status-bar padding, the 20 dp side margins and the header,
 * then the screen's content, leaving room at the bottom for the floating nav.
 */
@Composable
fun TabFrame(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    spacing: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        TsuHeader(title, trailing = trailing)
        content()
    }
}
