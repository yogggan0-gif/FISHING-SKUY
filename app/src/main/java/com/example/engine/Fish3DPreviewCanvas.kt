package com.example.engine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import com.example.model.FishMutation
import com.example.model.FishSpecies
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class Vec3(val x: Float, val y: Float, val z: Float)
private data class Tri3(
    val a: Vec3, val b: Vec3, val c: Vec3,
    val r: Float, val g: Float, val bl: Float
)

@Composable
fun Fish3DPreviewCanvas(
    species: FishSpecies,
    mutation: FishMutation,
    isSilhouette: Boolean,
    interactive: Boolean = true,
    modifier: Modifier = Modifier
) {
    var yaw by remember(species.id) { mutableFloatStateOf(0.55f) }
    var pitch by remember(species.id) { mutableFloatStateOf(0.22f) }
    var pulse by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(species.id, mutation) {
        while (true) {
            delay(33L)
            pulse += 0.08f
            if (!interactive) {
                yaw += 0.035f
            } else {
                yaw += 0.015f
            }
        }
    }

    val triangles = remember(species.id) {
        buildFishTriangles(species)
    }

    val dragModifier = if (interactive) {
        Modifier.pointerInput(species.id) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                yaw += dragAmount.x * 0.014f
                pitch = (pitch + dragAmount.y * 0.01f).coerceIn(-0.9f, 0.9f)
            }
        }
    } else Modifier

    Canvas(modifier = modifier.then(dragModifier)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val scale = size.minDimension * 0.34f
        val cyYaw = cos(yaw); val syYaw = sin(yaw)
        val cyPitch = cos(pitch); val syPitch = sin(pitch)

        fun rotate(v: Vec3): Vec3 {
            val x1 = v.x * cyYaw - v.z * syYaw
            val z1 = v.x * syYaw + v.z * cyYaw
            val y2 = v.y * cyPitch - z1 * syPitch
            val z2 = v.y * syPitch + z1 * cyPitch
            return Vec3(x1, y2, z2)
        }

        val projected = triangles.mapNotNull { tri ->
            val ra = rotate(tri.a)
            val rb = rotate(tri.b)
            val rc = rotate(tri.c)
            val ux = rb.x - ra.x; val uy = rb.y - ra.y; val uz = rb.z - ra.z
            val vx = rc.x - ra.x; val vy = rc.y - ra.y; val vz = rc.z - ra.z
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            val nnx = nx / len; val nny = ny / len; val nnz = nz / len
            if (nnz < -0.15f) return@mapNotNull null

            val avgZ = (ra.z + rb.z + rc.z) / 3f
            val light = (nnx * 0.45f + nny * 0.72f + nnz * 0.52f).coerceIn(0.22f, 1.0f)

            val color = if (isSilhouette) {
                Color(0xFF0F172A)
            } else {
                applyMutationTint(tri.r, tri.g, tri.bl, light, mutation, pulse, ra.y)
            }
            Triple(avgZ, Triple(ra, rb, rc), color)
        }.sortedBy { it.first }

        for ((_, pts, color) in projected) {
            val (a, b, c) = pts
            val p1x = cx + a.x * scale; val p1y = cy - a.y * scale
            val p2x = cx + b.x * scale; val p2y = cy - b.y * scale
            val p3x = cx + c.x * scale; val p3y = cy - c.y * scale
            val path = Path().apply {
                moveTo(p1x, p1y)
                lineTo(p2x, p2y)
                lineTo(p3x, p3y)
                close()
            }
            drawPath(path, color = color)
        }
    }
}

private fun applyMutationTint(
    r: Float, g: Float, b: Float,
    light: Float,
    mutation: FishMutation,
    pulse: Float,
    wy: Float
): Color {
    var cr = r * light
    var cg = g * light
    var cb = b * light
    when (mutation) {
        FishMutation.NORMAL -> Unit
        FishMutation.ALBINO -> {
            val shimmer = 0.85f + 0.15f * sin(pulse + wy * 4f)
            cr = (cr * 0.25f + 0.75f * light) * shimmer
            cg = (cg * 0.25f + 0.76f * light) * shimmer
            cb = (cb * 0.25f + 0.80f * light) * shimmer
        }
        FishMutation.GOLDEN -> {
            val glint = 0.85f + 0.2f * sin(pulse * 1.4f + wy * 5f)
            cr = (1.0f * light * glint).coerceIn(0f, 1f)
            cg = (0.78f * light * glint).coerceIn(0f, 1f)
            cb = (0.18f * light).coerceIn(0f, 1f)
        }
        FishMutation.ELECTRIC -> {
            val arc = 0.5f + 0.5f * sin(pulse * 2.5f + wy * 8f)
            cr = (cr * 0.4f + 0.1f + 0.2f * arc).coerceIn(0f, 1f)
            cg = (cg * 0.45f + 0.45f + 0.35f * arc).coerceIn(0f, 1f)
            cb = (cb * 0.5f + 0.55f + 0.45f * arc).coerceIn(0f, 1f)
        }
        FishMutation.ABYSSAL -> {
            val glow = 0.5f + 0.5f * sin(pulse * 1.6f + wy * 4f)
            cr = (cr * 0.3f + 0.26f + 0.25f * glow).coerceIn(0f, 1f)
            cg = (cg * 0.25f + 0.14f + 0.28f * (1f - glow)).coerceIn(0f, 1f)
            cb = (cb * 0.4f + 0.48f + 0.30f * glow).coerceIn(0f, 1f)
        }
    }
    return Color(cr.coerceIn(0f, 1f), cg.coerceIn(0f, 1f), cb.coerceIn(0f, 1f), 1f)
}

private fun buildFishTriangles(species: FishSpecies): List<Tri3> {
    val (pr, pg, pb) = species.primaryColorHex.toRgbTriple()
    val (sr, sg, sb) = species.secondaryColorHex.toRgbTriple()
    val normScale = 1.6f / species.bodyLength.coerceAtLeast(0.8f)
    val hl = species.bodyLength * 0.5f * normScale
    val hh = species.bodyHeight * 0.5f * normScale
    val hw = species.bodyWidth * 0.5f * normScale

    val nose = Vec3(hl * 1.05f, 0f, 0f)
    val midTop = Vec3(hl * 0.15f, hh, 0f)
    val midBot = Vec3(hl * 0.15f, -hh, 0f)
    val midRight = Vec3(hl * 0.15f, 0f, hw)
    val midLeft = Vec3(hl * 0.15f, 0f, -hw)

    val tailTop = Vec3(-hl * 0.72f, hh * 0.26f, 0f)
    val tailBot = Vec3(-hl * 0.72f, -hh * 0.26f, 0f)
    val tailRight = Vec3(-hl * 0.72f, 0f, hw * 0.35f)
    val tailLeft = Vec3(-hl * 0.72f, 0f, -hw * 0.35f)

    val finTop = Vec3(-hl * 1.25f, hh * 0.88f, 0f)
    val finBot = Vec3(-hl * 1.25f, -hh * 0.88f, 0f)
    val tailJoin = Vec3(-hl * 0.68f, 0f, 0f)

    val dorsalPeak = Vec3(-hl * 0.32f, hh * 1.42f, 0f)
    val dorsalBack = Vec3(-hl * 0.48f, hh * 0.45f, 0f)

    return listOf(
        // Head
        Tri3(nose, midTop, midRight, pr, pg, pb),
        Tri3(nose, midLeft, midTop, pr, pg, pb),
        Tri3(nose, midRight, midBot, sr, sg, sb),
        Tri3(nose, midBot, midLeft, sr, sg, sb),
        // Body upper
        Tri3(midTop, tailTop, midRight, pr, pg, pb),
        Tri3(tailTop, tailRight, midRight, pr * 0.92f, pg * 0.92f, pb * 0.92f),
        Tri3(midTop, midLeft, tailTop, pr, pg, pb),
        Tri3(tailTop, midLeft, tailLeft, pr * 0.92f, pg * 0.92f, pb * 0.92f),
        // Body lower
        Tri3(midRight, tailBot, midBot, sr, sg, sb),
        Tri3(midRight, tailRight, tailBot, sr, sg, sb),
        Tri3(midBot, tailBot, midLeft, sr, sg, sb),
        Tri3(tailBot, tailLeft, midLeft, sr, sg, sb),
        // Tail fin (both sides)
        Tri3(tailJoin, finTop, finBot, sr, sg, sb),
        Tri3(tailJoin, finBot, finTop, sr * 0.9f, sg * 0.9f, sb * 0.9f),
        // Dorsal fin (both sides)
        Tri3(midTop, dorsalPeak, dorsalBack, sr, sg, sb),
        Tri3(midTop, dorsalBack, dorsalPeak, sr * 0.9f, sg * 0.9f, sb * 0.9f)
    )
}
