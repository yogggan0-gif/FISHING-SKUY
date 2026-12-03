package com.example.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight flat-shaded low-poly 3D mesh builder.
 * Vertex format: [x, y, z, nx, ny, nz, r, g, b] (9 floats per vertex, 36 bytes stride).
 */
class LowPolyMesh(val vertexCount: Int, val buffer: FloatBuffer)

class MeshBuilder(initialTriCapacity: Int = 256) {
    private var data = FloatArray(initialTriCapacity * 27)
    private var count = 0

    fun clear() {
        count = 0
    }

    private fun ensureCapacity(extraFloats: Int) {
        if (count + extraFloats > data.size) {
            data = data.copyOf((data.size * 2).coerceAtLeast(count + extraFloats))
        }
    }

    fun addTriangle(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float
    ) {
        val ux = x2 - x1
        val uy = y2 - y1
        val uz = z2 - z1
        val vx = x3 - x1
        val vy = y3 - y1
        val vz = z3 - z1
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len
            ny /= len
            nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }

        ensureCapacity(27)
        val arr = data
        var i = count
        // V1
        arr[i++] = x1; arr[i++] = y1; arr[i++] = z1
        arr[i++] = nx; arr[i++] = ny; arr[i++] = nz
        arr[i++] = r; arr[i++] = g; arr[i++] = b
        // V2
        arr[i++] = x2; arr[i++] = y2; arr[i++] = z2
        arr[i++] = nx; arr[i++] = ny; arr[i++] = nz
        arr[i++] = r; arr[i++] = g; arr[i++] = b
        // V3
        arr[i++] = x3; arr[i++] = y3; arr[i++] = z3
        arr[i++] = nx; arr[i++] = ny; arr[i++] = nz
        arr[i++] = r; arr[i++] = g; arr[i++] = b
        count = i
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz

        // Front (+Z)
        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b)
        // Back (-Z)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b)
        // Top (+Y)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b)
        // Bottom (-Y)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b)
        // Right (+X)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b)
        // Left (-X)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b)
    }

    fun addQuad(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        x4: Float, y4: Float, z4: Float,
        r: Float, g: Float, b: Float
    ) {
        addTriangle(x1, y1, z1, x2, y2, z2, x3, y3, z3, r, g, b)
        addTriangle(x1, y1, z1, x3, y3, z3, x4, y4, z4, r, g, b)
    }

    fun addCone(
        cx: Float, by: Float, cz: Float,
        radius: Float, height: Float, segments: Int,
        r: Float, g: Float, b: Float
    ) {
        val topY = by + height
        for (i in 0 until segments) {
            val a0 = (2.0 * PI * i / segments).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
            val x0 = cx + cos(a0) * radius
            val z0 = cz + sin(a0) * radius
            val x1 = cx + cos(a1) * radius
            val z1 = cz + sin(a1) * radius
            addTriangle(x0, by, z0, x1, by, z1, cx, topY, cz, r, g, b)
            addTriangle(x1, by, z1, x0, by, z0, cx, by, cz, r * 0.8f, g * 0.8f, b * 0.8f)
        }
    }

    fun addPrismRock(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        r: Float, g: Float, b: Float
    ) {
        val topY = cy + ry
        val midY = cy + ry * 0.35f
        val botY = cy - ry * 0.3f
        val pts = Array(6) { idx ->
            val a = (idx * PI / 3.0).toFloat()
            val wobble = if (idx % 2 == 0) 1.0f else 0.78f
            Pair(cx + cos(a) * rx * wobble, cz + sin(a) * rz * wobble)
        }
        for (i in 0 until 6) {
            val n = (i + 1) % 6
            val (x0, z0) = pts[i]
            val (x1, z1) = pts[n]
            addTriangle(x0, botY, z0, x1, botY, z1, x1 * 0.7f + cx * 0.3f, midY, z1 * 0.7f + cz * 0.3f, r, g, b)
            addTriangle(x0, botY, z0, x1 * 0.7f + cx * 0.3f, midY, z1 * 0.7f + cz * 0.3f, x0 * 0.7f + cx * 0.3f, midY, z0 * 0.7f + cz * 0.3f, r, g, b)
            addTriangle(x0 * 0.7f + cx * 0.3f, midY, z0 * 0.7f + cz * 0.3f, x1 * 0.7f + cx * 0.3f, midY, z1 * 0.7f + cz * 0.3f, cx, topY, cz, r * 1.08f, g * 1.08f, b * 1.08f)
        }
    }

    fun addLowPolyFish(
        length: Float, height: Float, width: Float,
        pr: Float, pg: Float, pb: Float,
        sr: Float, sg: Float, sb: Float
    ) {
        val hl = length * 0.5f
        val hh = height * 0.5f
        val hw = width * 0.5f
        val noseX = hl * 1.05f
        val midX = hl * 0.15f
        val tailBaseX = -hl * 0.72f
        val tailTipX = -hl * 1.25f

        // Head pyramid (4 faces)
        addTriangle(noseX, 0f, 0f, midX, hh, 0f, midX, 0f, hw, pr, pg, pb)
        addTriangle(noseX, 0f, 0f, midX, 0f, -hw, midX, hh, 0f, pr, pg, pb)
        addTriangle(noseX, 0f, 0f, midX, 0f, hw, midX, -hh, 0f, sr, sg, sb)
        addTriangle(noseX, 0f, 0f, midX, -hh, 0f, midX, 0f, -hw, sr, sg, sb)

        // Body to tail base (4 faces)
        addTriangle(midX, hh, 0f, tailBaseX, hh * 0.25f, 0f, midX, 0f, hw, pr, pg, pb)
        addTriangle(tailBaseX, hh * 0.25f, 0f, tailBaseX, 0f, hw * 0.35f, midX, 0f, hw, pr * 0.92f, pg * 0.92f, pb * 0.92f)
        addTriangle(midX, hh, 0f, midX, 0f, -hw, tailBaseX, hh * 0.25f, 0f, pr, pg, pb)
        addTriangle(tailBaseX, hh * 0.25f, 0f, midX, 0f, -hw, tailBaseX, 0f, -hw * 0.35f, pr * 0.92f, pg * 0.92f, pb * 0.92f)

        addTriangle(midX, 0f, hw, tailBaseX, -hh * 0.25f, 0f, midX, -hh, 0f, sr, sg, sb)
        addTriangle(midX, 0f, hw, tailBaseX, 0f, hw * 0.35f, tailBaseX, -hh * 0.25f, 0f, sr, sg, sb)
        addTriangle(midX, -hh, 0f, tailBaseX, -hh * 0.25f, 0f, midX, 0f, -hw, sr, sg, sb)
        addTriangle(tailBaseX, -hh * 0.25f, 0f, tailBaseX, 0f, -hw * 0.35f, midX, 0f, -hw, sr, sg, sb)

        // Tail fin
        addTriangle(tailBaseX, 0f, 0f, tailTipX, hh * 0.85f, hw * 0.1f, tailTipX, -hh * 0.85f, hw * 0.1f, sr, sg, sb)
        addTriangle(tailBaseX, 0f, 0f, tailTipX, -hh * 0.85f, -hw * 0.1f, tailTipX, hh * 0.85f, -hw * 0.1f, sr * 0.9f, sg * 0.9f, sb * 0.9f)

        // Dorsal fin
        addTriangle(midX * 0.8f, hh * 0.85f, 0f, -hl * 0.35f, hh * 1.35f, 0f, -hl * 0.45f, hh * 0.5f, 0f, sr, sg, sb)
    }

    fun build(): LowPolyMesh {
        val bb = ByteBuffer.allocateDirect(count * 4)
            .order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(data, 0, count)
        fb.position(0)
        return LowPolyMesh(count / 9, fb)
    }
}

fun Long.toRgbTriple(): Triple<Float, Float, Float> {
    val r = ((this shr 16) and 0xFF) / 255f
    val g = ((this shr 8) and 0xFF) / 255f
    val b = (this and 0xFF) / 255f
    return Triple(r, g, b)
}
