package com.example.graphics

import android.opengl.GLES20
import com.example.data.AircraftCategory
import com.example.data.AircraftSpec
import com.example.data.AirportSpec
import com.example.data.EngineType
import com.example.sim.FlightPhysicsEngine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Interleaved vertex buffer mesh: [px, py, pz, nx, ny, nz, u, v, r, g, b, a] = 12 floats / vertex.
 */
class GlMesh(data: FloatArray, val vertexCount: Int) {
    val buffer: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(data)
            position(0)
        }

    fun draw(aPos: Int, aNormal: Int, aUv: Int, aColor: Int, drawMode: Int = GLES20.GL_TRIANGLES) {
        val stride = 12 * 4
        buffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, buffer)
        GLES20.glEnableVertexAttribArray(aPos)

        if (aNormal >= 0) {
            buffer.position(3)
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, stride, buffer)
            GLES20.glEnableVertexAttribArray(aNormal)
        }
        if (aUv >= 0) {
            buffer.position(6)
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, buffer)
            GLES20.glEnableVertexAttribArray(aUv)
        }
        buffer.position(8)
        GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, stride, buffer)
        GLES20.glEnableVertexAttribArray(aColor)

        GLES20.glDrawArrays(drawMode, 0, vertexCount)
    }
}

class MeshBuilder {
    private val verts = ArrayList<Float>(4096)

    fun vertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float, a: Float = 1f
    ) {
        verts.add(x); verts.add(y); verts.add(z)
        verts.add(nx); verts.add(ny); verts.add(nz)
        verts.add(u); verts.add(v)
        verts.add(r); verts.add(g); verts.add(b); verts.add(a)
    }

    fun tri(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float, a: Float = 1f,
        u1: Float = 0f, v1: Float = 0f,
        u2: Float = 1f, v2: Float = 0f,
        u3: Float = 0f, v3: Float = 1f
    ) {
        val ux = x2 - x1; val uy = y2 - y1; val uz = z2 - z1
        val vx = x3 - x1; val vy = y3 - y1; val vz = z3 - z1
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len
        vertex(x1, y1, z1, nx, ny, nz, u1, v1, r, g, b, a)
        vertex(x2, y2, z2, nx, ny, nz, u2, v2, r, g, b, a)
        vertex(x3, y3, z3, nx, ny, nz, u3, v3, r, g, b, a)
    }

    fun quad(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        x4: Float, y4: Float, z4: Float,
        r: Float, g: Float, b: Float, a: Float = 1f,
        uMax: Float = 1f, vMax: Float = 1f
    ) {
        tri(x1, y1, z1, x2, y2, z2, x3, y3, z3, r, g, b, a, 0f, 0f, uMax, 0f, uMax, vMax)
        tri(x1, y1, z1, x3, y3, z3, x4, y4, z4, r, g, b, a, 0f, 0f, uMax, vMax, 0f, vMax)
    }

    fun box(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, a: Float = 1f
    ) {
        val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        // Front (+Z)
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a)
        // Back (-Z)
        quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a)
        // Left (-X)
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a)
        // Right (+X)
        quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a)
        // Top (+Y)
        quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b, a)
        // Bottom (-Y)
        quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a)
    }

    fun taperedCylinderZ(
        cx: Float, cy: Float, zStart: Float, zEnd: Float,
        rStartX: Float, rStartY: Float,
        rEndX: Float, rEndY: Float,
        segments: Int,
        r: Float, g: Float, b: Float, a: Float = 1f,
        closeStart: Boolean = true,
        closeEnd: Boolean = true
    ) {
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val x00 = cx + c0 * rStartX; val y00 = cy + s0 * rStartY
            val x01 = cx + c1 * rStartX; val y01 = cy + s1 * rStartY
            val x10 = cx + c0 * rEndX; val y10 = cy + s0 * rEndY
            val x11 = cx + c1 * rEndX; val y11 = cy + s1 * rEndY
            quad(x00, y00, zStart, x10, y10, zEnd, x11, y11, zEnd, x01, y01, zStart, r, g, b, a)
            if (closeStart && rStartX > 0.01f) {
                tri(cx, cy, zStart, x01, y01, zStart, x00, y00, zStart, r * 0.9f, g * 0.9f, b * 0.9f, a)
            }
            if (closeEnd && rEndX > 0.01f) {
                tri(cx, cy, zEnd, x10, y10, zEnd, x11, y11, zEnd, r * 0.9f, g * 0.9f, b * 0.9f, a)
            }
        }
    }

    fun wingHalf(
        side: Float, // -1 left, +1 right
        rootX: Float, rootY: Float, rootZFront: Float, rootZBack: Float,
        tipX: Float, tipY: Float, tipZFront: Float, tipZBack: Float,
        rootThick: Float, tipThick: Float,
        r: Float, g: Float, b: Float
    ) {
        val x0 = rootX * side
        val x1 = tipX * side
        val ry0 = rootY - rootThick * 0.5f; val ry1 = rootY + rootThick * 0.5f
        val ty0 = tipY - tipThick * 0.5f; val ty1 = tipY + tipThick * 0.5f
        if (side > 0) {
            // Top
            quad(x0, ry1, rootZFront, x1, ty1, tipZFront, x1, ty1, tipZBack, x0, ry1, rootZBack, r, g, b)
            // Bottom
            quad(x0, ry0, rootZBack, x1, ty0, tipZBack, x1, ty0, tipZFront, x0, ry0, rootZFront, r * 0.85f, g * 0.85f, b * 0.85f)
            // Leading edge
            quad(x0, ry0, rootZFront, x1, ty0, tipZFront, x1, ty1, tipZFront, x0, ry1, rootZFront, r * 0.95f, g * 0.95f, b * 0.95f)
            // Trailing edge
            quad(x1, ty0, tipZBack, x0, ry0, rootZBack, x0, ry1, rootZBack, x1, ty1, tipZBack, r * 0.82f, g * 0.82f, b * 0.82f)
            // Tip
            quad(x1, ty0, tipZFront, x1, ty0, tipZBack, x1, ty1, tipZBack, x1, ty1, tipZFront, r, g, b)
        } else {
            quad(x1, ty1, tipZFront, x0, ry1, rootZFront, x0, ry1, rootZBack, x1, ty1, tipZBack, r, g, b)
            quad(x1, ty0, tipZBack, x0, ry0, rootZBack, x0, ry0, rootZFront, x1, ty0, tipZFront, r * 0.85f, g * 0.85f, b * 0.85f)
            quad(x1, ty0, tipZFront, x0, ry0, rootZFront, x0, ry1, rootZFront, x1, ty1, tipZFront, r * 0.95f, g * 0.95f, b * 0.95f)
            quad(x0, ry0, rootZBack, x1, ty0, tipZBack, x1, ty1, tipZBack, x0, ry1, rootZBack, r * 0.82f, g * 0.82f, b * 0.82f)
            quad(x1, ty0, tipZBack, x1, ty0, tipZFront, x1, ty1, tipZFront, x1, ty1, tipZBack, r, g, b)
        }
    }

    fun build(): GlMesh = GlMesh(verts.toFloatArray(), verts.size / 12)
}

data class AircraftMeshSet(
    val body: GlMesh,
    val gear: GlMesh,
    val propeller: GlMesh?,
    val propPositions: List<Triple<Float, Float, Float>>,
    val navLights: GlMesh,
    val flapsLeft: GlMesh,
    val flapsRight: GlMesh,
    val cameraChaseDist: Float,
    val cameraChaseHeight: Float,
    val cockpitY: Float,
    val cockpitZ: Float,
    val groundClearanceY: Float
)

object SceneMeshes {

    private fun rgb(hex: Long): Triple<Float, Float, Float> = Triple(
        ((hex shr 16) and 0xFF) / 255f,
        ((hex shr 8) and 0xFF) / 255f,
        (hex and 0xFF) / 255f
    )

    fun buildAircraft(spec: AircraftSpec): AircraftMeshSet {
        val (pr, pg, pb) = rgb(spec.primaryColorHex)
        val (ar, ag, ab) = rgb(spec.accentColorHex)
        val (sr, sg, sb) = rgb(spec.liveryStripeHex)
        val glassR = 0.14f; val glassG = 0.30f; val glassB = 0.45f
        val darkR = 0.18f; val darkG = 0.21f; val darkB = 0.26f

        val body = MeshBuilder()
        val gear = MeshBuilder()
        val nav = MeshBuilder()
        val flapL = MeshBuilder()
        val flapR = MeshBuilder()
        val propPositions = mutableListOf<Triple<Float, Float, Float>>()

        var chaseDist = 18f
        var chaseHeight = 5.2f
        var cockpitY = 1.6f
        var cockpitZ = -4.0f
        var groundY = 1.9f

        when (spec.category) {
            AircraftCategory.SMALL -> {
                // Cessna 172 Skyhawk (High wing, single prop, fixed-feel retractable strut for game feel)
                body.taperedCylinderZ(0f, 0f, -2.9f, -1.7f, 0.25f, 0.25f, 0.65f, 0.65f, 10, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.05f, -1.7f, 1.4f, 0.68f, 0.72f, 0.62f, 0.65f, 10, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.1f, 1.4f, 4.6f, 0.60f, 0.62f, 0.16f, 0.22f, 10, pr, pg, pb)
                // Spinner nose cone
                body.taperedCylinderZ(0f, 0f, -3.45f, -2.9f, 0.04f, 0.04f, 0.24f, 0.24f, 10, ar, ag, ab)
                // Cockpit windshield glass
                body.box(0f, 0.56f, -0.95f, 1.18f, 0.46f, 1.4f, glassR, glassG, glassB, 0.9f)
                // Livery stripe
                body.box(0f, 0.0f, 1.1f, 1.38f, 0.16f, 4.6f, ar, ag, ab)
                // High wings + struts
                body.wingHalf(-1f, 0.4f, 0.85f, -1.2f, 0.3f, 5.4f, 0.95f, -1.0f, 0.2f, 0.2f, 0.12f, pr, pg, pb)
                body.wingHalf(1f, 0.4f, 0.85f, -1.2f, 0.3f, 5.4f, 0.95f, -1.0f, 0.2f, 0.12f, 0.12f, pr, pg, pb)
                body.box(-2.1f, 0.2f, -0.35f, 0.08f, 1.55f, 0.09f, sr, sg, sb)
                body.box(2.1f, 0.2f, -0.35f, 0.08f, 1.55f, 0.09f, sr, sg, sb)
                // Horizontal & vertical tail
                body.wingHalf(-1f, 0.1f, 0.2f, 3.6f, 4.5f, 1.9f, 0.2f, 3.9f, 4.6f, 0.1f, 0.06f, ar, ag, ab)
                body.wingHalf(1f, 0.1f, 0.2f, 3.6f, 4.5f, 1.9f, 0.2f, 3.9f, 4.6f, 0.1f, 0.06f, ar, ag, ab)
                body.quad(0f, 0.25f, 3.1f, 0f, 0.25f, 4.65f, 0f, 1.95f, 4.5f, 0f, 1.95f, 3.85f, ar, ag, ab)
                body.box(0f, 1.1f, 4.15f, 0.08f, 1.6f, 0.9f, pr, pg, pb)
                // Flaps
                flapL.box(-2.2f, 0.86f, 0.45f, 2.3f, 0.08f, 0.38f, sr, sg, sb)
                flapR.box(2.2f, 0.86f, 0.45f, 2.3f, 0.08f, 0.38f, sr, sg, sb)
                // Gear
                gear.box(0f, -0.95f, -2.2f, 0.10f, 1.0f, 0.10f, darkR, darkG, darkB)
                gear.box(0f, -1.45f, -2.2f, 0.22f, 0.46f, 0.46f, 0.09f, 0.1f, 0.12f)
                gear.box(-1.25f, -0.95f, 0.0f, 0.12f, 1.05f, 0.14f, darkR, darkG, darkB)
                gear.box(1.25f, -0.95f, 0.0f, 0.12f, 1.05f, 0.14f, darkR, darkG, darkB)
                gear.box(-1.25f, -1.45f, 0.0f, 0.24f, 0.50f, 0.50f, 0.09f, 0.1f, 0.12f)
                gear.box(1.25f, -1.45f, 0.0f, 0.24f, 0.50f, 0.50f, 0.09f, 0.1f, 0.12f)
                // Nav lights
                nav.box(-5.45f, 0.96f, -0.4f, 0.28f, 0.24f, 0.28f, 1f, 0.15f, 0.15f)
                nav.box(5.45f, 0.96f, -0.4f, 0.28f, 0.24f, 0.28f, 0.1f, 1f, 0.25f)
                nav.box(0f, 2.02f, 4.3f, 0.24f, 0.24f, 0.24f, 1f, 0.15f, 0.15f)
                propPositions.add(Triple(0f, 0f, -3.52f))
                chaseDist = 14.5f; chaseHeight = 4.2f; cockpitY = 0.68f; cockpitZ = -1.25f; groundY = 1.72f
            }

            AircraftCategory.TRAINER -> {
                // T-6 Texan II Advanced Turboprop Trainer (Low wing, tandem bubble canopy, bright orange/white livery)
                body.taperedCylinderZ(0f, 0f, -3.8f, -2.0f, 0.24f, 0.24f, 0.62f, 0.66f, 12, ar, ag, ab)
                body.taperedCylinderZ(0f, 0.04f, -2.0f, 1.8f, 0.62f, 0.66f, 0.56f, 0.60f, 12, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.10f, 1.8f, 5.2f, 0.56f, 0.58f, 0.16f, 0.24f, 12, ar, ag, ab)
                // Spinner cone
                body.taperedCylinderZ(0f, 0f, -4.45f, -3.8f, 0.04f, 0.04f, 0.23f, 0.23f, 10, sr, sg, sb)
                // Tandem bubble canopy glass
                body.taperedCylinderZ(0f, 0.62f, -1.6f, 1.4f, 0.44f, 0.42f, 0.36f, 0.32f, 10, glassR, glassG, glassB, 0.90f)
                // Low tapered training wings
                body.wingHalf(-1f, 0.45f, -0.25f, -1.1f, 0.6f, 5.2f, 0.08f, -0.45f, 0.45f, 0.22f, 0.10f, pr, pg, pb)
                body.wingHalf(1f, 0.45f, -0.25f, -1.1f, 0.6f, 5.2f, 0.08f, -0.45f, 0.45f, 0.22f, 0.10f, pr, pg, pb)
                body.box(-4.2f, 0.05f, 0.0f, 1.6f, 0.14f, 0.95f, ar, ag, ab)
                body.box(4.2f, 0.05f, 0.0f, 1.6f, 0.14f, 0.95f, ar, ag, ab)
                // Tail
                body.wingHalf(-1f, 0.15f, 0.25f, 4.0f, 5.0f, 2.1f, 0.28f, 4.3f, 5.1f, 0.10f, 0.06f, sr, sg, sb)
                body.wingHalf(1f, 0.15f, 0.25f, 4.0f, 5.0f, 2.1f, 0.28f, 4.3f, 5.1f, 0.10f, 0.06f, sr, sg, sb)
                body.box(0f, 1.25f, 4.55f, 0.12f, 2.1f, 1.15f, ar, ag, ab)
                // Flaps
                flapL.box(-2.1f, -0.24f, 0.62f, 2.2f, 0.08f, 0.34f, sr, sg, sb)
                flapR.box(2.1f, -0.24f, 0.62f, 2.2f, 0.08f, 0.34f, sr, sg, sb)
                // Gear
                gear.box(0f, -0.95f, -2.6f, 0.12f, 1.0f, 0.12f, darkR, darkG, darkB)
                gear.box(0f, -1.45f, -2.6f, 0.24f, 0.44f, 0.44f, 0.09f, 0.10f, 0.12f)
                gear.box(-1.5f, -0.92f, 0.1f, 0.13f, 0.95f, 0.13f, darkR, darkG, darkB)
                gear.box(1.5f, -0.92f, 0.1f, 0.13f, 0.95f, 0.13f, darkR, darkG, darkB)
                gear.box(-1.5f, -1.42f, 0.1f, 0.24f, 0.48f, 0.48f, 0.09f, 0.10f, 0.12f)
                gear.box(1.5f, -1.42f, 0.1f, 0.24f, 0.48f, 0.48f, 0.09f, 0.10f, 0.12f)
                // Nav lights
                nav.box(-5.3f, 0.12f, 0.0f, 0.28f, 0.22f, 0.28f, 1f, 0.15f, 0.15f)
                nav.box(5.3f, 0.12f, 0.0f, 0.28f, 0.22f, 0.28f, 0.1f, 1f, 0.25f)
                nav.box(0f, 2.38f, 4.7f, 0.22f, 0.22f, 0.22f, 1f, 0.15f, 0.15f)
                propPositions.add(Triple(0f, 0f, -4.52f))
                chaseDist = 15.8f; chaseHeight = 4.4f; cockpitY = 0.78f; cockpitZ = -1.0f; groundY = 1.72f
            }

            AircraftCategory.PASSENGER -> {
                // ATR 72-600 Regional Twin Turboprop (High wing, T-tail, dual wing props)
                body.taperedCylinderZ(0f, 0f, -7.8f, -5.8f, 0.35f, 0.32f, 1.25f, 1.28f, 12, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.0f, -5.8f, 4.8f, 1.25f, 1.32f, 1.22f, 1.28f, 12, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.25f, 4.8f, 9.2f, 1.22f, 1.25f, 0.26f, 0.38f, 12, pr, pg, pb)
                // Cockpit glass & passenger stripe
                body.box(0f, 0.58f, -6.2f, 1.95f, 0.55f, 1.55f, glassR, glassG, glassB, 0.92f)
                body.box(0f, 0.12f, -0.5f, 2.54f, 0.26f, 10.6f, ar, ag, ab)
                // High wings
                body.wingHalf(-1f, 0.7f, 1.28f, -1.6f, 0.9f, 9.8f, 1.4f, -1.1f, 0.5f, 0.34f, 0.18f, pr, pg, pb)
                body.wingHalf(1f, 0.7f, 1.28f, -1.6f, 0.9f, 9.8f, 1.4f, -1.1f, 0.5f, 0.34f, 0.18f, pr, pg, pb)
                // Dual turboprop nacelles
                body.taperedCylinderZ(-3.3f, 0.95f, -2.5f, 0.6f, 0.42f, 0.42f, 0.34f, 0.34f, 10, ar, ag, ab)
                body.taperedCylinderZ(3.3f, 0.95f, -2.5f, 0.6f, 0.42f, 0.42f, 0.34f, 0.34f, 10, ar, ag, ab)
                // T-Tail
                body.box(0f, 2.1f, 7.9f, 0.28f, 3.6f, 2.0f, ar, ag, ab)
                body.wingHalf(-1f, 0.1f, 3.85f, 7.5f, 9.0f, 3.8f, 3.85f, 7.9f, 9.1f, 0.18f, 0.10f, sr, sg, sb)
                body.wingHalf(1f, 0.1f, 3.85f, 7.5f, 9.0f, 3.8f, 3.85f, 7.9f, 9.1f, 0.18f, 0.10f, sr, sg, sb)
                // Flaps
                flapL.box(-4.0f, 1.25f, 1.0f, 4.2f, 0.12f, 0.55f, sr, sg, sb)
                flapR.box(4.0f, 1.25f, 1.0f, 4.2f, 0.12f, 0.55f, sr, sg, sb)
                // Gear
                gear.box(0f, -1.45f, -5.2f, 0.18f, 1.4f, 0.18f, darkR, darkG, darkB)
                gear.box(0f, -2.1f, -5.2f, 0.42f, 0.65f, 0.65f, 0.08f, 0.09f, 0.1f)
                gear.box(-1.8f, -1.45f, 0.6f, 0.22f, 1.4f, 0.22f, darkR, darkG, darkB)
                gear.box(1.8f, -1.45f, 0.6f, 0.22f, 1.4f, 0.22f, darkR, darkG, darkB)
                gear.box(-1.8f, -2.1f, 0.6f, 0.50f, 0.72f, 0.72f, 0.08f, 0.09f, 0.1f)
                gear.box(1.8f, -2.1f, 0.6f, 0.50f, 0.72f, 0.72f, 0.08f, 0.09f, 0.1f)
                // Nav lights
                nav.box(-9.9f, 1.42f, -0.3f, 0.35f, 0.30f, 0.35f, 1f, 0.15f, 0.15f)
                nav.box(9.9f, 1.42f, -0.3f, 0.35f, 0.30f, 0.35f, 0.1f, 1f, 0.25f)
                nav.box(0f, 4.05f, 8.3f, 0.30f, 0.30f, 0.30f, 1f, 0.18f, 0.18f)
                propPositions.add(Triple(-3.3f, 0.95f, -2.65f))
                propPositions.add(Triple(3.3f, 0.95f, -2.65f))
                chaseDist = 25f; chaseHeight = 7.0f; cockpitY = 0.85f; cockpitZ = -6.0f; groundY = 2.45f
            }

            AircraftCategory.PRIVATE -> {
                // Gulfstream G650 Business Jet (Sleek dark metallic, rear twin engines, T-tail)
                body.taperedCylinderZ(0f, 0f, -9.2f, -6.5f, 0.22f, 0.20f, 1.05f, 1.08f, 12, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.0f, -6.5f, 4.8f, 1.05f, 1.12f, 1.05f, 1.10f, 12, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.2f, 4.8f, 9.8f, 1.05f, 1.08f, 0.25f, 0.35f, 12, pr, pg, pb)
                body.box(0f, 0.56f, -6.8f, 1.65f, 0.45f, 1.5f, glassR, glassG, glassB, 0.95f)
                body.box(0f, 0.06f, -0.8f, 2.18f, 0.18f, 11.2f, ar, ag, ab)
                // Swept wings + winglets
                body.wingHalf(-1f, 0.8f, -0.4f, -2.2f, 1.6f, 10.6f, 0.55f, 2.2f, 3.6f, 0.30f, 0.14f, pr, pg, pb)
                body.wingHalf(1f, 0.8f, -0.4f, -2.2f, 1.6f, 10.6f, 0.55f, 2.2f, 3.6f, 0.30f, 0.14f, pr, pg, pb)
                body.box(-10.55f, 1.25f, 2.95f, 0.14f, 1.35f, 1.1f, ar, ag, ab)
                body.box(10.55f, 1.25f, 2.95f, 0.14f, 1.35f, 1.1f, ar, ag, ab)
                // Rear fuselage twin jet engines
                body.taperedCylinderZ(-1.85f, 0.65f, 3.5f, 6.9f, 0.56f, 0.56f, 0.48f, 0.48f, 12, sr, sg, sb)
                body.taperedCylinderZ(1.85f, 0.65f, 3.5f, 6.9f, 0.56f, 0.56f, 0.48f, 0.48f, 12, sr, sg, sb)
                body.taperedCylinderZ(-1.85f, 0.65f, 6.9f, 7.1f, 0.36f, 0.36f, 0.32f, 0.32f, 10, 1f, 0.55f, 0.15f)
                body.taperedCylinderZ(1.85f, 0.65f, 6.9f, 7.1f, 0.36f, 0.36f, 0.32f, 0.32f, 10, 1f, 0.55f, 0.15f)
                // T-Tail
                body.box(0f, 2.15f, 8.2f, 0.28f, 3.5f, 2.3f, ar, ag, ab)
                body.wingHalf(-1f, 0.1f, 3.85f, 7.6f, 9.4f, 3.9f, 3.85f, 8.8f, 9.9f, 0.18f, 0.10f, pr, pg, pb)
                body.wingHalf(1f, 0.1f, 3.85f, 7.6f, 9.4f, 3.9f, 3.85f, 8.8f, 9.9f, 0.18f, 0.10f, pr, pg, pb)
                // Flaps
                flapL.box(-4.0f, -0.1f, 2.0f, 3.8f, 0.12f, 0.60f, ar, ag, ab)
                flapR.box(4.0f, -0.1f, 2.0f, 3.8f, 0.12f, 0.60f, ar, ag, ab)
                // Gear
                gear.box(0f, -1.35f, -6.2f, 0.18f, 1.3f, 0.18f, darkR, darkG, darkB)
                gear.box(0f, -2.0f, -6.2f, 0.42f, 0.62f, 0.62f, 0.08f, 0.09f, 0.1f)
                gear.box(-2.0f, -1.35f, 0.6f, 0.22f, 1.3f, 0.22f, darkR, darkG, darkB)
                gear.box(2.0f, -1.35f, 0.6f, 0.22f, 1.3f, 0.22f, darkR, darkG, darkB)
                gear.box(-2.0f, -2.0f, 0.6f, 0.52f, 0.72f, 0.72f, 0.08f, 0.09f, 0.1f)
                gear.box(2.0f, -2.0f, 0.6f, 0.52f, 0.72f, 0.72f, 0.08f, 0.09f, 0.1f)
                // Lights
                nav.box(-10.7f, 1.45f, 2.95f, 0.38f, 0.34f, 0.38f, 1f, 0.15f, 0.15f)
                nav.box(10.7f, 1.45f, 2.95f, 0.38f, 0.34f, 0.38f, 0.1f, 1f, 0.25f)
                nav.box(0f, 4.05f, 8.7f, 0.32f, 0.32f, 0.32f, 1f, 0.15f, 0.15f)
                chaseDist = 27f; chaseHeight = 7.4f; cockpitY = 0.8f; cockpitZ = -6.8f; groundY = 2.35f
            }

            AircraftCategory.CARGO -> {
                // Heavy 747-F Cargo Freighter (Upper hump, 4 underwing jet engines, wide wingspan)
                body.taperedCylinderZ(0f, 0f, -14.0f, -10.5f, 0.50f, 0.48f, 2.15f, 2.20f, 14, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.0f, -10.5f, 8.5f, 2.15f, 2.25f, 2.10f, 2.18f, 14, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.4f, 8.5f, 15.8f, 2.10f, 2.15f, 0.40f, 0.55f, 14, pr, pg, pb)
                // Iconic 747 upper deck hump
                body.taperedCylinderZ(0f, 1.45f, -11.0f, -2.5f, 1.45f, 1.2f, 1.65f, 1.45f, 12, pr, pg, pb)
                body.box(0f, 1.95f, -9.8f, 2.3f, 0.65f, 1.9f, glassR, glassG, glassB, 0.94f)
                // Cargo livery stripes
                body.box(0f, 0.2f, -1.5f, 4.38f, 0.48f, 19.0f, ar, ag, ab)
                body.box(0f, -0.35f, -1.5f, 4.38f, 0.30f, 19.0f, sr, sg, sb)
                // Wide swept wings
                body.wingHalf(-1f, 1.8f, -0.7f, -4.5f, 2.5f, 18.2f, 1.2f, 4.5f, 6.8f, 0.65f, 0.22f, pr, pg, pb)
                body.wingHalf(1f, 1.8f, -0.7f, -4.5f, 2.5f, 18.2f, 1.2f, 4.5f, 6.8f, 0.65f, 0.22f, pr, pg, pb)
                body.box(-18.1f, 2.35f, 5.6f, 0.20f, 2.2f, 1.6f, ar, ag, ab)
                body.box(18.1f, 2.35f, 5.6f, 0.20f, 2.2f, 1.6f, ar, ag, ab)
                // 4 underwing jet engines
                for (ex in listOf(-10.2f, -5.8f, 5.8f, 10.2f)) {
                    val ez = if (kotlin.math.abs(ex) > 8f) 1.6f else -1.1f
                    body.taperedCylinderZ(ex, -1.25f, ez - 2.1f, ez + 2.1f, 0.85f, 0.85f, 0.72f, 0.72f, 12, ar, ag, ab)
                    body.taperedCylinderZ(ex, -1.25f, ez - 2.2f, ez - 2.0f, 0.65f, 0.65f, 0.65f, 0.65f, 10, darkR, darkG, darkB)
                }
                // Tail stabilizers
                body.wingHalf(-1f, 0.5f, 0.5f, 11.4f, 14.5f, 7.2f, 1.0f, 13.8f, 15.6f, 0.35f, 0.16f, pr, pg, pb)
                body.wingHalf(1f, 0.5f, 0.5f, 11.4f, 14.5f, 7.2f, 1.0f, 13.8f, 15.6f, 0.35f, 0.16f, pr, pg, pb)
                body.box(0f, 3.6f, 12.6f, 0.52f, 6.2f, 3.8f, ar, ag, ab)
                // Flaps
                flapL.box(-8.0f, -0.1f, 3.2f, 8.2f, 0.20f, 1.0f, sr, sg, sb)
                flapR.box(8.0f, -0.1f, 3.2f, 8.2f, 0.20f, 1.0f, sr, sg, sb)
                // Gear
                gear.box(0f, -2.5f, -9.8f, 0.34f, 2.2f, 0.34f, darkR, darkG, darkB)
                gear.box(0f, -3.5f, -9.8f, 0.78f, 1.0f, 1.0f, 0.08f, 0.09f, 0.1f)
                for (gx in listOf(-3.2f, 3.2f)) {
                    gear.box(gx, -2.5f, 1.2f, 0.38f, 2.2f, 0.38f, darkR, darkG, darkB)
                    gear.box(gx, -3.5f, 1.2f, 1.05f, 1.15f, 1.85f, 0.08f, 0.09f, 0.1f)
                }
                // Nav lights
                nav.box(-18.3f, 2.6f, 5.6f, 0.55f, 0.50f, 0.55f, 1f, 0.15f, 0.15f)
                nav.box(18.3f, 2.6f, 5.6f, 0.55f, 0.50f, 0.55f, 0.1f, 1f, 0.25f)
                nav.box(0f, 6.85f, 13.6f, 0.45f, 0.45f, 0.45f, 1f, 0.15f, 0.15f)
                chaseDist = 42f; chaseHeight = 11.8f; cockpitY = 2.15f; cockpitZ = -10.0f; groundY = 4.05f
            }

            AircraftCategory.COMMERCIAL -> {
                // AeroLiners 737-800 (Swept low wings, winglets, twin underwing turbofans)
                body.taperedCylinderZ(0f, 0f, -11.2f, -8.2f, 0.34f, 0.32f, 1.48f, 1.52f, 14, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.0f, -8.2f, 6.2f, 1.48f, 1.56f, 1.45f, 1.52f, 14, pr, pg, pb)
                body.taperedCylinderZ(0f, 0.35f, 6.2f, 12.2f, 1.45f, 1.50f, 0.30f, 0.44f, 14, pr, pg, pb)
                // Cockpit windshield glass
                body.box(0f, 0.68f, -8.6f, 2.2f, 0.56f, 1.75f, glassR, glassG, glassB, 0.94f)
                // Livery stripes
                body.box(0f, 0.12f, -1.0f, 3.04f, 0.26f, 14.5f, ar, ag, ab)
                body.box(0f, -0.22f, -1.0f, 3.02f, 0.14f, 14.5f, sr, sg, sb)
                // Passenger windows row
                for (wz in -6..5) {
                    body.box(-1.49f, 0.42f, wz * 1.0f, 0.06f, 0.20f, 0.32f, 0.85f, 0.94f, 1f)
                    body.box(1.49f, 0.42f, wz * 1.0f, 0.06f, 0.20f, 0.32f, 0.85f, 0.94f, 1f)
                }
                // Low swept wings + winglets
                body.wingHalf(-1f, 1.25f, -0.55f, -2.8f, 1.8f, 12.8f, 0.85f, 2.6f, 4.3f, 0.42f, 0.16f, pr, pg, pb)
                body.wingHalf(1f, 1.25f, -0.55f, -2.8f, 1.8f, 12.8f, 0.85f, 2.6f, 4.3f, 0.42f, 0.16f, pr, pg, pb)
                body.box(-12.7f, 1.78f, 3.45f, 0.16f, 1.85f, 1.3f, ar, ag, ab)
                body.box(12.7f, 1.78f, 3.45f, 0.16f, 1.85f, 1.3f, ar, ag, ab)
                // Twin underwing turbofans
                for (ex in listOf(-4.2f, 4.2f)) {
                    body.taperedCylinderZ(ex, -1.05f, -2.6f, 0.7f, 0.78f, 0.78f, 0.64f, 0.64f, 12, ar, ag, ab)
                    body.taperedCylinderZ(ex, -1.05f, -2.68f, -2.52f, 0.58f, 0.58f, 0.58f, 0.58f, 10, darkR, darkG, darkB)
                    body.box(ex, -0.35f, -0.9f, 0.28f, 0.65f, 1.6f, darkR, darkG, darkB)
                }
                // Tail stabilizers
                body.wingHalf(-1f, 0.4f, 0.45f, 8.8f, 11.4f, 5.2f, 0.75f, 10.6f, 12.1f, 0.22f, 0.12f, pr, pg, pb)
                body.wingHalf(1f, 0.4f, 0.45f, 8.8f, 11.4f, 5.2f, 0.75f, 10.6f, 12.1f, 0.22f, 0.12f, pr, pg, pb)
                body.box(0f, 2.7f, 10.0f, 0.36f, 4.6f, 2.9f, ar, ag, ab)
                // Flaps
                flapL.box(-5.2f, -0.15f, 2.2f, 4.8f, 0.14f, 0.72f, sr, sg, sb)
                flapR.box(5.2f, -0.15f, 2.2f, 4.8f, 0.14f, 0.72f, sr, sg, sb)
                // Landing gear
                gear.box(0f, -1.75f, -7.8f, 0.22f, 1.55f, 0.22f, darkR, darkG, darkB)
                gear.box(0f, -2.50f, -7.8f, 0.52f, 0.72f, 0.72f, 0.08f, 0.09f, 0.1f)
                gear.box(-2.4f, -1.75f, 0.8f, 0.26f, 1.55f, 0.26f, darkR, darkG, darkB)
                gear.box(2.4f, -1.75f, 0.8f, 0.26f, 1.55f, 0.26f, darkR, darkG, darkB)
                gear.box(-2.4f, -2.50f, 0.8f, 0.68f, 0.82f, 0.88f, 0.08f, 0.09f, 0.1f)
                gear.box(2.4f, -2.50f, 0.8f, 0.68f, 0.82f, 0.88f, 0.08f, 0.09f, 0.1f)
                // Nav & beacon lights
                nav.box(-12.9f, 2.0f, 3.45f, 0.45f, 0.40f, 0.45f, 1f, 0.15f, 0.15f)
                nav.box(12.9f, 2.0f, 3.45f, 0.45f, 0.40f, 0.45f, 0.1f, 1f, 0.25f)
                nav.box(0f, 5.15f, 10.6f, 0.36f, 0.36f, 0.36f, 1f, 0.15f, 0.15f)
                chaseDist = 31f; chaseHeight = 8.4f; cockpitY = 1.0f; cockpitZ = -8.4f; groundY = 2.92f
            }
        }

        val propellerMesh = if (spec.engineType == EngineType.PROP_SINGLE || spec.engineType == EngineType.TURBOPROP_TWIN) {
            MeshBuilder().apply {
                val len = if (spec.engineType == EngineType.PROP_SINGLE) 1.75f else 2.25f
                box(0f, 0f, 0f, len, 0.16f, 0.06f, 0.15f, 0.18f, 0.22f)
                box(0f, 0f, 0f, 0.16f, len, 0.06f, 0.15f, 0.18f, 0.22f)
                box(0f, 0f, -0.02f, len * 0.92f, 0.05f, 0.07f, 0.96f, 0.78f, 0.18f)
            }.build()
        } else null

        return AircraftMeshSet(
            body = body.build(),
            gear = gear.build(),
            propeller = propellerMesh,
            propPositions = propPositions,
            navLights = nav.build(),
            flapsLeft = flapL.build(),
            flapsRight = flapR.build(),
            cameraChaseDist = chaseDist,
            cameraChaseHeight = chaseHeight,
            cockpitY = cockpitY,
            cockpitZ = cockpitZ,
            groundClearanceY = groundY
        )
    }

    fun buildRunwayMesh(airport: AirportSpec): GlMesh {
        val hw = airport.runwayWidthM * 0.5f
        val hl = airport.runwayLengthM * 0.5f
        return MeshBuilder().apply {
            quad(-hw, 0.18f, hl, hw, 0.18f, hl, hw, 0.18f, -hl, -hw, 0.18f, -hl, 1f, 1f, 1f, 1f, 1f, 1f)
        }.build()
    }

    fun buildTerrainMesh(airport: AirportSpec): GlMesh {
        val mb = MeshBuilder()
        val grid = 72
        val extent = 9500f
        val step = (extent * 2f) / grid
        val (gr, gg, gb) = airport.groundColorRgb
        val (mr, mg, mbc) = airport.mountainColorRgb

        for (iz in 0 until grid) {
            val z0 = -extent + iz * step
            val z1 = z0 + step
            for (ix in 0 until grid) {
                val x0 = -extent + ix * step
                val x1 = x0 + step

                val h00 = FlightPhysicsEngine.getTerrainHeight(x0, z0, airport)
                val h10 = FlightPhysicsEngine.getTerrainHeight(x1, z0, airport)
                val h11 = FlightPhysicsEngine.getTerrainHeight(x1, z1, airport)
                val h01 = FlightPhysicsEngine.getTerrainHeight(x0, z1, airport)

                val avgH = (h00 + h10 + h11 + h01) * 0.25f
                val isWater = airport.waterEnabled && x0 < -720f && avgH < 2f

                val cr: Float; val cg: Float; val cb: Float
                if (isWater) {
                    val shore = ((x0 + 720f) / -280f).coerceIn(0f, 1f)
                    cr = 0.05f + (1f - shore) * 0.08f
                    cg = 0.22f + (1f - shore) * 0.16f
                    cb = 0.42f + (1f - shore) * 0.16f
                } else {
                    val mBlend = (avgH / airport.mountainHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val ridgeVar = (sin(x0 * 0.0018f) * cos(z0 * 0.0015f)) * 0.035f
                    cr = (gr + (mr - gr) * mBlend + ridgeVar).coerceIn(0f, 1f)
                    cg = (gg + (mg - gg) * mBlend + ridgeVar).coerceIn(0f, 1f)
                    cb = (gb + (mbc - gb) * mBlend + ridgeVar * 0.8f).coerceIn(0f, 1f)
                }
                val uv0x = x0 / 420f; val uv0z = z0 / 420f
                val uv1x = x1 / 420f; val uv1z = z1 / 420f
                mb.tri(x0, h00, z0, x0, h01, z1, x1, h11, z1, cr, cg, cb, 1f, uv0x, uv0z, uv0x, uv1z, uv1x, uv1z)
                mb.tri(x0, h00, z0, x1, h11, z1, x1, h10, z0, cr, cg, cb, 1f, uv0x, uv0z, uv1x, uv1z, uv1x, uv0z)
            }
        }
        return mb.build()
    }

    data class AirportComplexMeshes(
        val concreteAndBuildings: GlMesh,
        val glassTerminals: GlMesh,
        val lightsWhite: GlMesh,
        val lightsAmber: GlMesh
    )

    fun buildAirportComplex(airport: AirportSpec): AirportComplexMeshes {
        val solid = MeshBuilder()
        val glass = MeshBuilder()
        val whiteLights = MeshBuilder()
        val amberLights = MeshBuilder()
        val hw = airport.runwayWidthM * 0.5f
        val hl = airport.runwayLengthM * 0.5f

        // Parallel taxiway & apron connectors
        solid.quad(hw + 75f, 0.12f, hl - 100f, hw + 115f, 0.12f, hl - 100f, hw + 115f, 0.12f, -hl + 100f, hw + 75f, 0.12f, -hl + 100f, 0.25f, 0.27f, 0.31f)
        // Taxiway connectors
        for (cz in listOf(-hl + 220f, 0f, hl - 220f)) {
            solid.quad(hw, 0.13f, cz + 28f, hw + 78f, 0.13f, cz + 28f, hw + 78f, 0.13f, cz - 28f, hw, 0.13f, cz - 28f, 0.26f, 0.28f, 0.32f)
        }
        // Main concrete apron / parking stands
        solid.quad(hw + 115f, 0.11f, 480f, hw + 360f, 0.11f, 480f, hw + 360f, 0.11f, -480f, hw + 115f, 0.11f, -480f, 0.42f, 0.44f, 0.47f)

        // Modern Passenger Terminal Building + Jetbridges
        solid.box(hw + 320f, 16f, 0f, 65f, 32f, 540f, 0.78f, 0.82f, 0.88f)
        solid.box(hw + 320f, 34f, 0f, 76f, 4f, 560f, 0.22f, 0.28f, 0.36f)
        glass.box(hw + 286f, 14f, 0f, 4f, 24f, 500f, 1f, 1f, 1f)
        for (jz in listOf(-190f, -95f, 0f, 95f, 190f)) {
            solid.box(hw + 258f, 9f, jz, 54f, 5f, 7f, 0.65f, 0.70f, 0.78f)
        }

        // Control Tower
        val tx = hw + 260f; val tz = -390f
        solid.box(tx, 34f, tz, 16f, 68f, 16f, 0.86f, 0.88f, 0.92f)
        solid.box(tx, 72f, tz, 30f, 10f, 30f, 0.26f, 0.32f, 0.40f)
        glass.box(tx, 72f, tz, 31.5f, 7f, 31.5f, 0.8f, 0.95f, 1f)
        solid.box(tx, 79f, tz, 34f, 3f, 34f, 0.18f, 0.22f, 0.28f)
        amberLights.box(tx, 84f, tz, 3.2f, 3.2f, 3.2f, 1f, 0.35f, 0.12f)

        // Hangars with curved-style upper ridge roofs
        for (hz in listOf(420f, 560f)) {
            solid.box(hw + 260f, 14f, hz, 85f, 28f, 96f, 0.56f, 0.60f, 0.66f)
            solid.box(hw + 260f, 29f, hz, 90f, 4f, 100f, 0.24f, 0.30f, 0.38f)
            solid.box(hw + 260f, 33f, hz, 54f, 4f, 100f, 0.30f, 0.37f, 0.46f)
            // Hangar open dark door frame
            solid.box(hw + 216f, 10f, hz, 2f, 20f, 70f, 0.12f, 0.15f, 0.20f)
        }

        // Airport Ground Support Vehicles (Pushback tug, fuel tanker truck, baggage tractor + luggage carts)
        val apronBaseX = hw + 175f
        for (vz in listOf(-140f, 50f, 220f)) {
            // Fuel tanker truck (white cab + cylindrical tank + yellow safety band)
            solid.box(apronBaseX, 2.2f, vz, 3.6f, 3.2f, 5.2f, 0.94f, 0.95f, 0.98f)
            solid.taperedCylinderZ(apronBaseX, 3.4f, vz + 2.8f, vz + 12.2f, 1.85f, 1.85f, 1.85f, 1.85f, 10, 0.88f, 0.90f, 0.94f)
            solid.box(apronBaseX, 3.4f, vz + 7.5f, 3.85f, 0.45f, 8.6f, 1.0f, 0.72f, 0.10f)
            solid.box(apronBaseX - 1.5f, 0.9f, vz + 1.0f, 0.8f, 1.6f, 1.6f, 0.1f, 0.1f, 0.12f)
            solid.box(apronBaseX + 1.5f, 0.9f, vz + 1.0f, 0.8f, 1.6f, 1.6f, 0.1f, 0.1f, 0.12f)
            amberLights.box(apronBaseX, 4.4f, vz + 0.5f, 0.7f, 0.6f, 0.7f, 1f, 0.75f, 0.15f)

            // Pushback tug tractor
            solid.box(apronBaseX - 18f, 1.5f, vz + 16f, 3.4f, 2.2f, 5.6f, 0.96f, 0.74f, 0.16f)
            solid.box(apronBaseX - 18f, 2.8f, vz + 15.2f, 2.6f, 1.4f, 2.8f, 0.18f, 0.24f, 0.34f)
        }

        // Baggage Cart Train + Colorful 3D Suitcases / Luggage stacks near jetbridges
        for (bz in listOf(-85f, 108f)) {
            val bx = hw + 215f
            // Tractor cab
            solid.box(bx, 1.4f, bz, 2.4f, 2.0f, 3.8f, 0.22f, 0.52f, 0.86f)
            // Two linked luggage trailers stacked with suitcases
            for (cIdx in 1..2) {
                val cz = bz + cIdx * 5.8f
                solid.box(bx, 0.75f, cz, 2.6f, 0.55f, 4.4f, 0.34f, 0.36f, 0.40f)
                solid.box(bx - 0.5f, 1.5f, cz - 0.8f, 1.1f, 0.95f, 1.3f, 0.86f, 0.22f, 0.20f) // Red suitcase
                solid.box(bx + 0.5f, 1.4f, cz - 0.6f, 0.95f, 0.85f, 1.2f, 0.18f, 0.48f, 0.88f) // Blue suitcase
                solid.box(bx - 0.2f, 1.45f, cz + 0.9f, 1.2f, 0.88f, 1.1f, 0.95f, 0.68f, 0.16f) // Amber suitcase
                solid.box(bx + 0.3f, 2.25f, cz - 0.4f, 0.85f, 0.68f, 1.0f, 0.18f, 0.68f, 0.45f) // Green carry-on
            }
        }

        // Note: Real textured 3D parked airliners (A320.glb and B787.glb) are rendered at these gates in FlightRenderer.

        // Distant City Skyline (if enabled for this airport)
        if (airport.skylineEnabled) {
            val rng = Random(airport.id.hashCode())
            for (i in 0 until 26) {
                val sx = if (i % 2 == 0) hw + 850f + rng.nextFloat() * 1400f else -hw - 1100f - rng.nextFloat() * 1100f
                val sz = -2200f + rng.nextFloat() * 4400f
                val bh = 65f + rng.nextFloat() * 210f
                val bw = 42f + rng.nextFloat() * 68f
                val baseH = FlightPhysicsEngine.getTerrainHeight(sx, sz, airport)
                glass.box(sx, baseH + bh * 0.5f, sz, bw, bh, bw, 0.65f, 0.72f, 0.82f)
                amberLights.box(sx, baseH + bh + 2f, sz, 4f, 4f, 4f, 1f, 0.25f, 0.20f)
            }
        }

        // Runway edge lights & approach rabbit lights
        var lz = -hl
        while (lz <= hl) {
            whiteLights.box(-hw - 3.5f, 1.0f, lz, 1.6f, 1.6f, 1.6f, 1f, 0.96f, 0.82f)
            whiteLights.box(hw + 3.5f, 1.0f, lz, 1.6f, 1.6f, 1.6f, 1f, 0.96f, 0.82f)
            lz += 120f
        }
        // Approach centerlights south of threshold (+Z)
        for (i in 1..10) {
            val az = hl + i * 95f
            amberLights.box(0f, 1.5f, az, 3.2f, 2.2f, 3.2f, 1f, 0.78f, 0.32f)
            if (i == 3 || i == 6) {
                amberLights.box(-14f, 1.5f, az, 2.4f, 2.0f, 2.4f, 1f, 0.78f, 0.32f)
                amberLights.box(14f, 1.5f, az, 2.4f, 2.0f, 2.4f, 1f, 0.78f, 0.32f)
            }
        }
        // Green threshold lights at landing end
        for (i in -3..3) {
            whiteLights.box(i * (hw / 3.5f), 1.4f, hl + 4f, 2.2f, 2.0f, 2.2f, 0.25f, 1f, 0.45f)
        }

        return AirportComplexMeshes(
            concreteAndBuildings = solid.build(),
            glassTerminals = glass.build(),
            lightsWhite = whiteLights.build(),
            lightsAmber = amberLights.build()
        )
    }

    fun buildCloudCluster(): GlMesh {
        val mb = MeshBuilder()
        val rng = Random(2026)
        // Sculpted smooth cumulus puffs with bright sunlit tops and cool shadowed undersides
        for (p in 0 until 8) {
            val ox = (rng.nextFloat() - 0.5f) * 280f
            val oy = (rng.nextFloat() - 0.45f) * 44f
            val oz = (rng.nextFloat() - 0.5f) * 200f
            val rx = 68f + rng.nextFloat() * 72f
            val ry = 24f + rng.nextFloat() * 28f
            val rz = 62f + rng.nextFloat() * 68f
            addSmoothCloudPuff(mb, ox, oy, oz, rx, ry, rz, rings = 6, segs = 12)
        }
        return mb.build()
    }

    private fun addSmoothCloudPuff(
        mb: MeshBuilder,
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        rings: Int, segs: Int
    ) {
        for (i in 0 until rings) {
            val lat0 = (PI * (-0.5 + i.toDouble() / rings)).toFloat()
            val lat1 = (PI * (-0.5 + (i + 1).toDouble() / rings)).toFloat()
            val y0 = sin(lat0); val r0 = cos(lat0)
            val y1 = sin(lat1); val r1 = cos(lat1)

            // Soft cumulus vertical color ramp: warm white crest, cool blue-gray base
            val t0 = (y0 * 0.5f + 0.5f).coerceIn(0f, 1f)
            val t1 = (y1 * 0.5f + 0.5f).coerceIn(0f, 1f)
            val c0r = 0.72f + 0.27f * t0; val c0g = 0.78f + 0.21f * t0; val c0b = 0.88f + 0.12f * t0
            val c1r = 0.72f + 0.27f * t1; val c1g = 0.78f + 0.21f * t1; val c1b = 0.88f + 0.12f * t1

            for (j in 0 until segs) {
                val lon0 = (2.0 * PI * j / segs).toFloat()
                val lon1 = (2.0 * PI * (j + 1) / segs).toFloat()
                val cos0 = cos(lon0); val sin0 = sin(lon0)
                val cos1 = cos(lon1); val sin1 = sin(lon1)

                val x00 = cx + r0 * cos0 * rx; val z00 = cz + r0 * sin0 * rz; val py00 = cy + y0 * ry
                val x10 = cx + r0 * cos1 * rx; val z10 = cz + r0 * sin1 * rz
                val x11 = cx + r1 * cos1 * rx; val z11 = cz + r1 * sin1 * rz; val py11 = cy + y1 * ry
                val x01 = cx + r1 * cos0 * rx; val z01 = cz + r1 * sin0 * rz

                mb.vertex(x00, py00, z00, r0 * cos0, y0, r0 * sin0, 0f, 0f, c0r, c0g, c0b, 0.76f)
                mb.vertex(x01, py11, z01, r1 * cos0, y1, r1 * sin0, 0f, 1f, c1r, c1g, c1b, 0.76f)
                mb.vertex(x11, py11, z11, r1 * cos1, y1, r1 * sin1, 1f, 1f, c1r, c1g, c1b, 0.76f)

                mb.vertex(x00, py00, z00, r0 * cos0, y0, r0 * sin0, 0f, 0f, c0r, c0g, c0b, 0.76f)
                mb.vertex(x11, py11, z11, r1 * cos1, y1, r1 * sin1, 1f, 1f, c1r, c1g, c1b, 0.76f)
                mb.vertex(x10, py00, z10, r0 * cos1, y0, r0 * sin1, 1f, 0f, c0r, c0g, c0b, 0.76f)
            }
        }
    }

    fun buildShadowQuad(): GlMesh = MeshBuilder().apply {
        quad(-0.5f, 0f, 0.5f, 0.5f, 0f, 0.5f, 0.5f, 0f, -0.5f, -0.5f, 0f, -0.5f, 1f, 1f, 1f, 1f)
    }.build()

    fun buildWaypointRing(): GlMesh {
        val mb = MeshBuilder()
        val segs = 20
        val rOuter = 96f
        val rInner = 84f
        val step = (2.0 * PI / segs).toFloat()
        for (i in 0 until segs) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val rr = if (i % 2 == 0) 0.22f else 1.0f
            val gg = if (i % 2 == 0) 0.85f else 0.74f
            val bb = if (i % 2 == 0) 1.0f else 0.20f
            mb.quad(
                c0 * rInner, s0 * rInner, -4f,
                c1 * rInner, s1 * rInner, -4f,
                c1 * rOuter, s1 * rOuter, 4f,
                c0 * rOuter, s0 * rOuter, 4f,
                rr, gg, bb, 0.90f
            )
            mb.quad(
                c0 * rOuter, s0 * rOuter, 4f,
                c1 * rOuter, s1 * rOuter, 4f,
                c1 * rInner, s1 * rInner, -4f,
                c0 * rInner, s0 * rInner, -4f,
                rr, gg, bb, 0.90f
            )
        }
        return mb.build()
    }

    fun buildCockpitFrame(): GlMesh {
        val mb = MeshBuilder()
        val darkR = 0.08f; val darkG = 0.11f; val darkB = 0.15f
        val trimR = 0.14f; val trimG = 0.18f; val trimB = 0.24f
        // Anti-glare dashboard coaming below windshield
        mb.box(0f, -0.52f, -1.25f, 2.5f, 0.36f, 0.72f, darkR, darkG, darkB)
        // Central avionics pedestal (supports throttle quadrant)
        mb.box(0f, -0.78f, -0.82f, 0.54f, 0.40f, 0.68f, trimR, trimG, trimB)
        // Dual passenger / pilot seat side headrests framing periphery
        mb.box(-0.78f, -0.25f, 0.12f, 0.36f, 0.68f, 0.16f, 0.15f, 0.19f, 0.26f)
        mb.box(0.78f, -0.25f, 0.12f, 0.36f, 0.68f, 0.16f, 0.15f, 0.19f, 0.26f)
        // Left & right canopy pillars
        mb.box(-0.98f, 0.12f, -1.15f, 0.10f, 1.15f, 0.14f, trimR, trimG, trimB)
        mb.box(0.98f, 0.12f, -1.15f, 0.10f, 1.15f, 0.14f, trimR, trimG, trimB)
        // Center windshield mullion
        mb.box(0f, 0.22f, -1.18f, 0.055f, 0.98f, 0.08f, trimR, trimG, trimB)
        // Overhead eyebrow panel & HUD combiner glass tint
        mb.box(0f, 0.68f, -1.10f, 2.25f, 0.18f, 0.34f, darkR, darkG, darkB)
        mb.box(0f, 0.18f, -0.92f, 0.42f, 0.24f, 0.015f, 0.16f, 0.85f, 0.65f, 0.16f)
        return mb.build()
    }

    fun buildThrottleLeverMesh(): GlMesh = MeshBuilder().apply {
        box(-0.07f, 0.10f, 0f, 0.025f, 0.20f, 0.025f, 0.72f, 0.76f, 0.82f)
        box(0.07f, 0.10f, 0f, 0.025f, 0.20f, 0.025f, 0.72f, 0.76f, 0.82f)
        box(0f, 0.21f, 0f, 0.22f, 0.045f, 0.055f, 0.16f, 0.18f, 0.22f)
    }.build()

    fun buildTowerRadarMesh(): GlMesh = MeshBuilder().apply {
        box(0f, 0f, 0f, 16f, 2.4f, 2.2f, 0.92f, 0.94f, 0.98f)
        box(0f, 1.8f, 0f, 4.0f, 1.6f, 1.8f, 1.0f, 0.32f, 0.16f)
    }.build()

    fun buildFollowMeVanMesh(): GlMesh = MeshBuilder().apply {
        box(0f, 1.4f, 0f, 2.6f, 2.0f, 4.8f, 0.98f, 0.76f, 0.14f)
        box(0f, 2.2f, -0.4f, 2.3f, 0.85f, 2.0f, 0.16f, 0.22f, 0.30f)
        box(0f, 2.95f, 0f, 1.1f, 0.45f, 0.5f, 1f, 0.55f, 0.05f)
    }.build()

    fun buildWindsockMesh(): GlMesh = MeshBuilder().apply {
        box(0f, 0f, 0.9f, 0.95f, 0.95f, 1.8f, 1.0f, 0.38f, 0.10f)
        box(0f, 0f, 2.5f, 0.78f, 0.78f, 1.4f, 0.96f, 0.96f, 0.98f)
        box(0f, 0f, 3.7f, 0.58f, 0.58f, 1.1f, 1.0f, 0.38f, 0.10f)
    }.build()

    fun buildYokeMesh(): GlMesh {
        val mb = MeshBuilder()
        val r = 0.16f; val g = 0.19f; val b = 0.24f
        mb.box(0f, 0f, 0f, 0.34f, 0.08f, 0.05f, r, g, b)
        mb.box(-0.18f, 0.08f, 0f, 0.06f, 0.22f, 0.05f, 0.22f, 0.26f, 0.32f)
        mb.box(0.18f, 0.08f, 0f, 0.06f, 0.22f, 0.05f, 0.22f, 0.26f, 0.32f)
        return mb.build()
    }

    fun buildUnitCube(): GlMesh = MeshBuilder().apply {
        box(0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f)
    }.build()

    fun buildSkyDome(): GlMesh = MeshBuilder().apply {
        val s = 1f
        // Inverted cube surrounding camera
        quad(-s, -s, s, -s, s, s, s, s, s, s, -s, s, 1f, 1f, 1f)
        quad(s, -s, -s, s, s, -s, -s, s, -s, -s, -s, -s, 1f, 1f, 1f)
        quad(-s, -s, -s, -s, s, -s, -s, s, s, -s, -s, s, 1f, 1f, 1f)
        quad(s, -s, s, s, s, s, s, s, -s, s, -s, -s, 1f, 1f, 1f)
        quad(-s, s, s, -s, s, -s, s, s, -s, s, s, s, 1f, 1f, 1f)
        quad(-s, -s, -s, -s, -s, s, s, -s, s, s, -s, -s, 1f, 1f, 1f)
    }.build()

    fun buildRainStreaks(): GlMesh {
        val mb = MeshBuilder()
        val rng = Random(99)
        for (i in 0 until 240) {
            val rx = (rng.nextFloat() - 0.5f) * 85f
            val ry = (rng.nextFloat() - 0.5f) * 52f
            val rz = (rng.nextFloat() - 0.5f) * 85f
            val len = 3.2f + rng.nextFloat() * 2.5f
            mb.vertex(rx, ry, rz, 0f, 1f, 0f, 0f, 0f, 0.78f, 0.88f, 1f, 0.42f)
            mb.vertex(rx - 0.4f, ry - len, rz, 0f, 1f, 0f, 0f, 1f, 0.78f, 0.88f, 1f, 0.12f)
        }
        return mb.build()
    }
}
