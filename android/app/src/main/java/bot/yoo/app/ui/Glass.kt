package bot.yoo.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val GlassFill = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f)))
private val GlassEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f)))

/** Frosted glass card. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Int = 28,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(corner.dp)
    Column(
        modifier
            .clip(shape)
            .background(GlassFill)
            .border(1.dp, GlassEdge, shape)
            .padding(22.dp),
        content = content,
    )
}

/** Pill-shaped glass button. Primary = blue/violet tint. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = if (primary) {
        Brush.linearGradient(listOf(YooColors.Blue.copy(alpha = 0.85f), YooColors.Violet.copy(alpha = 0.75f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f)))
    }
    val edge = if (primary) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), YooColors.Blue.copy(alpha = 0.3f)))
    } else GlassEdge
    Box(
        modifier
            .scale(if (pressed) 0.97f else 1f)
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(fill)
            // top "shine" line, like light on glass
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.18f), 0.45f to Color.Transparent))
            .border(1.dp, edge, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !loading,
                onClick = onClick,
            )
            .padding(horizontal = 22.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text(
                text,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.5f),
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )
        }
    }
}

/** Glass text field. */
@Composable
fun YooField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        trailingIcon = trailing,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = YooColors.Text,
            unfocusedTextColor = YooColors.Text,
            focusedContainerColor = Color.White.copy(alpha = 0.07f),
            unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
            focusedBorderColor = YooColors.Blue.copy(alpha = 0.8f),
            unfocusedBorderColor = YooColors.Line,
            focusedLabelColor = YooColors.Muted,
            unfocusedLabelColor = YooColors.Muted,
            cursorColor = YooColors.Blue,
        ),
    )
}

/**
 * The yoo.bot logo: a rotating 3D sphere of dots.
 * [level] (0..1) makes it pulse with your voice; [active] speeds it up.
 */
@Composable
fun DotOrb(
    modifier: Modifier = Modifier,
    level: Float = 0f,
    active: Boolean = false,
    dots: Int = 260,
) {
    val points = remember(dots) {
        val golden = PI * (3 - sqrt(5.0))
        List(dots) { i ->
            val y = 1 - (i / (dots - 1f)) * 2
            val r = sqrt(1 - y * y)
            val th = golden * i
            Triple((cos(th) * r).toFloat(), y, (sin(th) * r).toFloat())
        }
    }
    val transition = rememberInfiniteTransition(label = "orb")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(if (active) 9000 else 18000, easing = LinearEasing)),
        label = "spin",
    )
    val breathe by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "breathe",
    )
    Canvas(modifier) {
        val tiltX = -0.45f
        val cy0 = cos(spin); val sy0 = sin(spin)
        val cx0 = cos(tiltX); val sx0 = sin(tiltX)
        val pulse = 1f + 0.02f * breathe + 0.12f * level
        val radius = size.minDimension * 0.36f * pulse
        val center = Offset(size.width / 2, size.height / 2)

        // glow
        drawCircle(
            Brush.radialGradient(
                listOf(YooColors.Blue.copy(alpha = 0.22f + 0.25f * level), Color.Transparent),
                center = center,
                radius = size.minDimension * 0.55f,
            ),
            radius = size.minDimension * 0.55f,
            center = center,
        )

        val projected = points.map { (px, py, pz) ->
            var x = px * cy0 + pz * sy0
            var z = -px * sy0 + pz * cy0
            val y = py * cx0 - z * sx0
            z = py * sx0 + z * cx0
            val persp = 1f / (1.9f - z * 0.45f)
            Triple(center.x + x * radius * persp * 1.5f, center.y + y * radius * persp * 1.5f, z)
        }.sortedBy { it.third }

        val unit = size.minDimension / 300f
        for ((x, y, z) in projected) {
            val d = (z + 1f) / 2f
            val dot = (0.7f + 2.6f * d * d) * unit
            val color = Color(
                red = (70 + (235 - 70) * d) / 255f,
                green = (110 + (245 - 110) * d) / 255f,
                blue = 1f,
                alpha = 0.15f + 0.85f * d,
            )
            drawCircle(color, radius = dot, center = Offset(x, y))
        }
    }
}

@Composable
fun BrandRow(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        DotOrb(Modifier.size(30.dp), dots = 90)
        Spacer(Modifier.width(8.dp))
        Text("yoo", color = YooColors.Text, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        Text(".", color = YooColors.Blue, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        Text("bot", color = YooColors.Text, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
    }
}

/** A row of pill choices, like a segmented control. [selected] = -1 for none. */
@Composable
fun ChoiceRow(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) YooColors.Blue.copy(alpha = 0.38f) else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (on) YooColors.Text else YooColors.Muted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
