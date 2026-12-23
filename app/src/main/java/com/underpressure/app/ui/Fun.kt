package com.underpressure.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.Gamification
import com.underpressure.app.data.Reading
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

fun greeting(name: String, now: LocalTime = LocalTime.now()): String {
    val first = name.trim().split(" ").firstOrNull().orEmpty()
    val base = when (now.hour) {
        in 5..11 -> "¡Buen día"
        in 12..19 -> "¡Buenas tardes"
        else -> "¡Buenas noches"
    }
    return if (first.isBlank()) "$base!" else "$base, $first!"
}

/** Corazón que late (doble latido, como el de verdad). */
@Composable
fun BeatingHeart(size: Dp, color: Color = Color(0xFFE63946), fast: Boolean = false) {
    val tr = rememberInfiniteTransition(label = "beat")
    val period = if (fast) 650 else 1100
    val scale by tr.animateFloat(
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = period
                1f at 0
                1.22f at (period * 0.11f).toInt()
                1f at (period * 0.22f).toInt()
                1.14f at (period * 0.33f).toInt()
                1f at (period * 0.5f).toInt()
            },
        ),
        label = "beatScale",
    )
    Icon(
        Icons.Filled.Favorite,
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(size).graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    )
}

/** Número que "cuenta" hasta su valor. */
@Composable
fun CountUpText(value: Int, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontWeight: FontWeight? = null) {
    val shown by animateIntAsState(value, tween(800, easing = FastOutSlowInEasing), label = "count")
    Text("$shown", style = style, modifier = modifier, color = color, fontWeight = fontWeight)
}

@Composable
private fun pressScale(interaction: MutableInteractionSource): Float {
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) 0.93f else 1f,
        spring(dampingRatio = 0.4f, stiffness = 700f),
        label = "press",
    )
    return s
}

/** Botón que rebota al tocarlo. */
@Composable
fun FunButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val s = pressScale(interaction)
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        interactionSource = interaction,
        modifier = modifier.graphicsLayer {
            scaleX = s
            scaleY = s
        },
        content = content,
    )
}

@Composable
fun FunOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val s = pressScale(interaction)
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.graphicsLayer {
            scaleX = s
            scaleY = s
        },
        content = content,
    )
}

private class Particle(
    val angle: Float,
    val speed: Float,
    val size: Float,
    val color: Color,
    val spin: Float,
    val round: Boolean,
)

private val confettiColors = listOf(
    Color(0xFFE63946), Color(0xFFFFB703), Color(0xFF06D6A0), Color(0xFF118AB2),
    Color(0xFFEF476F), Color(0xFF8338EC), Color(0xFFFFD166),
)

/** Explosión de papelitos que caen con gravedad. */
@Composable
fun ConfettiBurst(key: Any, modifier: Modifier = Modifier) {
    val particles = remember(key) {
        val rnd = Random(key.hashCode())
        List(90) {
            Particle(
                angle = (-160f + rnd.nextFloat() * 140f) * (Math.PI / 180f).toFloat(),
                speed = 0.55f + rnd.nextFloat() * 0.9f,
                size = 6f + rnd.nextFloat() * 9f,
                color = confettiColors[rnd.nextInt(confettiColors.size)],
                spin = -720f + rnd.nextFloat() * 1440f,
                round = rnd.nextInt(3) == 0,
            )
        }
    }
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { t.animateTo(1f, tween(2400, easing = LinearEasing)) }
    Canvas(modifier) {
        val time = t.value * 2.4f
        val origin = Offset(size.width / 2f, size.height * 0.42f)
        val unit = size.minDimension
        particles.forEach { p ->
            val x = origin.x + cos(p.angle) * p.speed * unit * time
            val y = origin.y + sin(p.angle) * p.speed * unit * time + 0.9f * unit * time * time
            val alpha = (1f - t.value).coerceIn(0f, 1f)
            val px = p.size * density / 2.5f
            if (p.round) {
                drawCircle(p.color.copy(alpha = alpha), px / 2f, Offset(x, y))
            } else {
                rotate(p.spin * time, Offset(x, y)) {
                    drawRect(p.color.copy(alpha = alpha), Offset(x - px / 2f, y - px / 4f), Size(px, px / 2f))
                }
            }
        }
    }
}

/** Festejo al guardar una toma. Si el valor es de crisis, en vez de festejo muestra un aviso. */
@Composable
fun CelebrationOverlay(reading: Reading, streak: Int, onDone: () -> Unit) {
    val crisis = reading.category == BpCategory.SEVERE
    LaunchedEffect(reading) {
        if (!crisis) {
            delay(if (reading.category == BpCategory.NORMAL) 2800 else 7000)
            onDone()
        }
    }
    val pop = remember(reading) { Animatable(0.3f) }
    LaunchedEffect(reading) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (!crisis) onDone() },
        contentAlignment = Alignment.Center,
    ) {
        if (!crisis) ConfettiBurst(reading.timestamp, Modifier.fillMaxSize())
        Card(
            modifier = Modifier
                .padding(32.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (crisis) {
                    Text("🚨", fontSize = 44.sp)
                    Text("Valor muy alto", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                } else {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF06D6A0)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(40.dp)) }
                    Text("¡Registrado!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Text(
                    "${reading.sys}/${reading.dia}",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text("${Gamification.heart(reading.category)} ${reading.category.label}", style = MaterialTheme.typography.titleMedium)
                if (crisis) {
                    Text(
                        com.underpressure.app.data.BpExplain.summary(BpCategory.SEVERE),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = onDone) { Text("Entendido") }
                } else {
                    if (reading.category != BpCategory.NORMAL) {
                        Text(
                            com.underpressure.app.data.BpExplain.full(reading.sys, reading.dia),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        Gamification.cheer(reading.timestamp / 1000),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (streak >= 2) {
                        Spacer(Modifier.height(4.dp))
                        Text("🔥 $streak días seguidos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Anillos que se expanden, para la pantalla de alarma. */
@Composable
fun PulseRings(modifier: Modifier = Modifier, color: Color = Color(0xFFE63946)) {
    val tr = rememberInfiniteTransition(label = "rings")
    val t by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "ringT")
    Canvas(modifier) {
        val maxR = size.minDimension / 2f
        for (i in 0 until 3) {
            val p = (t + i / 3f) % 1f
            drawCircle(color.copy(alpha = (1f - p) * 0.45f), radius = maxR * (0.35f + 0.65f * p), center = center)
        }
    }
}

/** Chip de racha con una llamita que se mueve. */
@Composable
fun StreakChip(streak: Int, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "flame")
    val wobble by tr.animateFloat(-8f, 8f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "wobble")
    androidx.compose.foundation.layout.Row(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(Color(0xFFFFB703).copy(alpha = 0.18f))
            .padding(PaddingValues(horizontal = 12.dp, vertical = 6.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🔥", fontSize = 18.sp, modifier = Modifier.graphicsLayer { rotationZ = if (streak > 0) wobble else 0f })
        Spacer(Modifier.size(6.dp))
        CountUpText(streak, MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(4.dp))
        Text(if (streak == 1) "día" else "días", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun FullWidthSpacer(h: Int) = Spacer(Modifier.fillMaxWidth().height(h.dp))

/** Pide o cambia el nombre. Con [welcome] es la bienvenida del primer uso. */
@Composable
fun NameDialog(initial: String, welcome: Boolean, onDone: (String?) -> Unit) {
    var name by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { onDone(null) },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (welcome) {
                    BeatingHeart(44.dp)
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    if (welcome) "¡Te damos la bienvenida a Under Pressure!" else "Tu nombre",
                    textAlign = TextAlign.Center,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (welcome) {
                    Text(
                        "Tu registro de presión y remedios. Todo queda guardado solo en este teléfono.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("¿Cómo te llamas?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Aparece en el saludo y en tus informes PDF. Puedes cambiarlo cuando quieras en Ajustes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name) }) { Text(if (welcome) "Empezar" else "Guardar") }
        },
        dismissButton = {
            TextButton(onClick = { onDone(null) }) { Text(if (welcome) "Ahora no" else "Cancelar") }
        },
    )
}
