package ie.shoonya.yantra.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import ie.shoonya.yantra.domain.MarkGate
import ie.shoonya.yantra.ui.components.drawPartialPath
import ie.shoonya.yantra.ui.components.markGatePath
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The splash, in two stages, and **neither is ever cut off mid-stroke.**
 *
 * **Stage one, always (~0.8s):** the gate draws itself on, the bindu drops into it, the name rises
 * under it. If the workspaces were ready by then — the usual case — the app opens on that finished
 * mark. It used to leave the moment seeding finished, which on a quick start was halfway round the
 * gate: a sentence cut off before its full stop.
 *
 * **Stage two, only if still waiting:** a ring traces itself round the bindu and lets itself go,
 * slowly, again and again, and after a while one line says what is happening. A loop is allowed
 * here and nowhere else at rest (the motion law in YantraGlyph): this is not rest, it is waiting,
 * and a still screen that is secretly busy reads as frozen. A quick start never sees it, so it
 * cannot flash. When the wait ends the ring finishes the stroke it is on — closes, or lets go —
 * in a quarter of a second, and only then does the app open.
 */
@Composable
fun SplashScreen(nav: NavHostController) {
    val y = Yantra.colors
    val container = appContainer()

    val gate = remember { Animatable(0f) }
    val bindu = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    // The waiting ring: drawn from [tail] to [head], each 0..1 of a turn from the top.
    val head = remember { Animatable(0f) }
    val tail = remember { Animatable(0f) }
    val note = remember { Animatable(0f) }
    var waiting by remember { mutableStateOf(false) }
    val ready = remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        container.seeding.join()
        ready.value = true
    }
    LaunchedEffect(Unit) {
        // Stage one.
        coroutineScope {
            launch { words.animateTo(1f, tween(420, delayMillis = 180, easing = LinearOutSlowInEasing)) }
            gate.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
            bindu.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
        }
        if (ready.value) {
            delay(140)          // a beat on the finished mark, so it is seen whole
        } else {
            // Stage two.
            waiting = true
            coroutineScope {
                val loop = launch {
                    launch {
                        delay(1600)
                        note.animateTo(1f, tween(500, easing = LinearOutSlowInEasing))
                    }
                    while (true) {
                        tail.snapTo(0f)
                        head.snapTo(0f)
                        head.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
                        tail.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
                    }
                }
                while (!ready.value) delay(16)
                loop.cancel()
                // Finish the stroke in hand: a ring being drawn closes; one being let go, goes.
                if (head.value < 1f) head.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
                else tail.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            }
            delay(120)
        }
        // As-long-as-needed, then Home. It used to go one step further and open Today on top of
        // Home; Home is the week now and opens on today, so it *is* that screen.
        nav.navigate(Routes.HOME) {
            popUpTo(Routes.SPLASH) { inclusive = true }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(y.page)
            .semantics {
                contentDescription = if (waiting) "Opening your workspaces" else "Yantra"
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // The tinted tile this once sat in is gone: the bhupura is already an enclosure.
            Canvas(Modifier.size(96.dp)) {
                val s = size.minDimension
                val u = s / MarkGate.UNITS
                drawPartialPath(markGatePath(s), gate.value, y.checkOutline, u * MarkGate.STROKE_PAGE)
                // Inside the gates' bend (walls at 4 and 24) and clear of the bindu (3.6).
                val sweep = (head.value - tail.value) * 360f
                if (sweep > 0.5f) {
                    val r = 6.4f * u
                    drawArc(
                        color = y.checkOutline,
                        startAngle = -90f + tail.value * 360f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = center.copy(x = center.x - r, y = center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                        style = Stroke(u * MarkGate.STROKE_PAGE * 0.8f, cap = StrokeCap.Round),
                    )
                }
                if (bindu.value > 0f) {
                    drawCircle(y.accent, radius = 3.6f * u * bindu.value, center = center)
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.graphicsLayer {
                    alpha = words.value
                    translationY = (1f - words.value) * 10.dp.toPx()
                },
            ) {
                Text("Yantra", fontFamily = YantraDisplay, fontSize = YantraType.wordmark, fontWeight = FontWeight.W700, letterSpacing = (-0.5).sp, color = y.textPrimary)
                Text(
                    "Yet Another Notes, Todos & Reminder App",
                    fontSize = YantraType.meta,
                    fontWeight = FontWeight.W600,
                    color = y.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 40.dp),
                )
            }
        }
        // Said only once the wait is long enough to need saying; the space is kept either way, so
        // nothing above it moves when it arrives.
        Text(
            "Opening your workspaces…",
            fontSize = YantraType.meta,
            color = y.textDim,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 72.dp)
                .height(24.dp)
                .graphicsLayer { alpha = note.value },
        )
    }
}
