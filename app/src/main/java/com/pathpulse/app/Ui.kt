package com.pathpulse.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pathpulse.core.Turn

object Pp {
    val Navy = Color(0xFF10264A)
    val Navy2 = Color(0xFF1B3663)
    val Turquoise = Color(0xFF62C6BA)
    val Powder = Color(0xFFD3E6F3)
    val Cream = Color(0xFFFBF6EA)
    val Yellow = Color(0xFFFFE89A)
    val Slate = Color(0xFF3F4E68)
    val Line = Color(0xFFE6F0F7)
    val White = Color(0xFFFFFFFF)
}

@Composable
fun PathPulseApp(vm: AssistantViewModel) {
    val state by vm.ui.collectAsState()
    val view = LocalView.current
    view.keepScreenOn = state.settings.on(Toggle.KEEP_SCREEN_ON)
    val density = LocalDensity.current
    val scale = if (state.settings.on(Toggle.LARGE_TEXT)) 1.15f else 1f
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pp.Navy, onPrimary = Pp.Cream, secondary = Pp.Turquoise, onSecondary = Pp.Navy,
            background = Pp.Cream, onBackground = Pp.Navy, surface = Pp.White, onSurface = Pp.Navy,
        )
    ) {
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * scale)) {
            val activate = state.screen == Screen.ACTIVATE
            Column(
                Modifier.fillMaxSize().background(if (activate) Pp.Navy else Pp.Cream).safeDrawingPadding()
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (state.screen) {
                        Screen.ACTIVATE -> ActivateScreen(vm)
                        Screen.HOME -> HomeScreen(vm, state)
                        Screen.NAVIGATE -> NavigateScreen(vm, state)
                        Screen.SCHOOL -> SchoolScreen(vm, state)
                        Screen.WRISTBAND -> WristbandScreen(vm, state)
                        Screen.SETTINGS -> SettingsScreen(vm, state)
                        Screen.CONNECTIVITY -> ConnectivityScreen(vm, state)
                    }
                }
                if (!activate) BottomBar(state.screen) { vm.open(it) }
            }
        }
    }
}

// ---------- Shared pieces ----------

@Composable
fun PpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Pp.Navy,
    content: Color = Pp.Cream,
    outlined: Boolean = false,
    minHeight: Dp = 56.dp,
    fontSize: TextUnit = 18.sp,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = minHeight),
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
        border = if (outlined) BorderStroke(2.dp, content) else null,
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(text, fontWeight = FontWeight.Bold, fontSize = fontSize, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun PpCard(
    modifier: Modifier = Modifier,
    color: Color = Pp.White,
    contentColor: Color = Pp.Navy,
    border: Color? = Pp.Powder,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = color,
        contentColor = contentColor,
        border = border?.let { BorderStroke(2.dp, it) },
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
fun ScreenTitle(text: String, color: Color = Pp.Navy) {
    Text(text, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.semantics { heading() })
}

@Composable
fun Label(text: String, color: Color = Pp.Slate) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun ScreenColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
fun MicIcon(size: Dp, color: Color = Pp.Navy) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
        drawRoundRect(color, Offset(w * 0.375f, w * 0.125f), Size(w * 0.25f, w * 0.46f), CornerRadius(w * 0.125f, w * 0.125f), style = stroke)
        drawArc(color, 0f, 180f, false, Offset(w * 0.21f, w * 0.17f), Size(w * 0.58f, w * 0.58f), style = stroke)
        drawLine(color, Offset(w * 0.5f, w * 0.75f), Offset(w * 0.5f, w * 0.875f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
    }
}

@Composable
fun BandIcon(size: Dp, color: Color = Pp.Navy) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(color, Offset(w * 0.29f, w * 0.29f), Size(w * 0.42f, w * 0.42f), CornerRadius(w * 0.12f, w * 0.12f), style = stroke)
        drawRect(color, Offset(w * 0.375f, w * 0.125f), Size(w * 0.25f, w * 0.165f), style = stroke)
        drawRect(color, Offset(w * 0.375f, w * 0.71f), Size(w * 0.25f, w * 0.165f), style = stroke)
    }
}

@Composable
fun TurnIcon(turn: Turn, size: Dp, color: Color = Pp.Navy) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val p = Path()
        when (turn) {
            Turn.LEFT -> {
                p.moveTo(w * 0.75f, w * 0.85f); p.lineTo(w * 0.75f, w * 0.4f); p.lineTo(w * 0.2f, w * 0.4f)
                p.moveTo(w * 0.38f, w * 0.22f); p.lineTo(w * 0.2f, w * 0.4f); p.lineTo(w * 0.38f, w * 0.58f)
            }
            Turn.RIGHT -> {
                p.moveTo(w * 0.25f, w * 0.85f); p.lineTo(w * 0.25f, w * 0.4f); p.lineTo(w * 0.8f, w * 0.4f)
                p.moveTo(w * 0.62f, w * 0.22f); p.lineTo(w * 0.8f, w * 0.4f); p.lineTo(w * 0.62f, w * 0.58f)
            }
            Turn.STRAIGHT -> {
                p.moveTo(w * 0.5f, w * 0.85f); p.lineTo(w * 0.5f, w * 0.15f)
                p.moveTo(w * 0.28f, w * 0.37f); p.lineTo(w * 0.5f, w * 0.15f); p.lineTo(w * 0.72f, w * 0.37f)
            }
        }
        drawPath(p, color, style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun LogoMark(size: Dp, background: Color = Pp.Navy, line: Color = Pp.Turquoise) {
    Surface(Modifier.size(size), shape = RoundedCornerShape(size * 0.3f), color = background) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val p = Path()
            p.moveTo(w * 0.17f, w * 0.55f); p.lineTo(w * 0.32f, w * 0.55f); p.lineTo(w * 0.4f, w * 0.32f)
            p.lineTo(w * 0.52f, w * 0.7f); p.lineTo(w * 0.6f, w * 0.47f); p.lineTo(w * 0.7f, w * 0.47f)
            drawPath(p, line, style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(Pp.Yellow, radius = w * 0.085f, center = Offset(w * 0.8f, w * 0.47f))
        }
    }
}

@Composable
fun StatusBadge(ok: Boolean, size: Dp = 28.dp) {
    Surface(Modifier.size(size), shape = CircleShape, color = if (ok) Pp.Navy else Pp.Yellow, border = BorderStroke(2.dp, Pp.Navy)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (ok) Icons.Filled.Check else Icons.Filled.Warning,
                contentDescription = if (ok) "Working" else "Needs attention",
                tint = if (ok) Pp.Cream else Pp.Navy,
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}

@Composable
fun OnOffSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Surface(
        modifier = Modifier
            .size(width = 76.dp, height = 48.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label; stateDescription = if (on) "On" else "Off" },
        shape = RoundedCornerShape(24.dp),
        color = if (on) Pp.Navy else Pp.White,
        contentColor = if (on) Pp.Cream else Pp.Navy,
        border = BorderStroke(2.dp, Pp.Navy),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(if (on) "On" else "Off", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

// ---------- Bottom bar ----------

@Composable
fun BottomBar(current: Screen, onOpen: (Screen) -> Unit) {
    val selected = if (current == Screen.CONNECTIVITY) Screen.SETTINGS else current
    Surface(color = Pp.White, border = BorderStroke(1.dp, Pp.Powder)) {
        Row(Modifier.fillMaxWidth().height(76.dp)) {
            BarItem("Home", Icons.Filled.Home, selected == Screen.HOME, Modifier.weight(1f)) { onOpen(Screen.HOME) }
            BarItem("Navigate", Icons.Filled.LocationOn, selected == Screen.NAVIGATE, Modifier.weight(1f)) { onOpen(Screen.NAVIGATE) }
            BarItem("School", Icons.Filled.Place, selected == Screen.SCHOOL, Modifier.weight(1f)) { onOpen(Screen.SCHOOL) }
            BarItem("Band", null, selected == Screen.WRISTBAND, Modifier.weight(1f)) { onOpen(Screen.WRISTBAND) }
            BarItem("Settings", Icons.Filled.Settings, selected == Screen.SETTINGS, Modifier.weight(1f)) { onOpen(Screen.SETTINGS) }
        }
    }
}

@Composable
private fun BarItem(label: String, icon: ImageVector?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) Pp.Navy else Pp.Slate
    Surface(
        onClick = onClick,
        modifier = modifier.height(76.dp).semantics { stateDescription = if (selected) "Selected" else "Not selected" },
        color = Pp.White,
        contentColor = color,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.width(44.dp).height(4.dp).background(if (selected) Pp.Navy else Pp.White))
            Spacer(Modifier.height(8.dp))
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp)) else BandIcon(26.dp, color)
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}
