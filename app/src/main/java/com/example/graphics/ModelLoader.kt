package com.example.graphics

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class LoadedModelResult(
    val mesh: GlMesh,
    val displayName: String,
    val triangleCount: Int,
    val vertexCount: Int,
    val formatLabel: String
)

/**
 * Lightweight, zero-dependency Wavefront (.OBJ) and binary glTF 2.0 (.GLB) 3D model loader
 * optimized for Android OpenGL ES 2.0. Auto-centers and scales imported meshes to target wingspan/length.
 */
object ModelLoader {

    private const val TAG = "ModelLoader"
    private const val MAX_VERTICES_PER_MESH = 120_000

    fun loadFromUri(
        context: Context,
        uri: Uri,
        displayName: String,
        targetSizeMeters: Float = 22f
    ): Result<LoadedModelResult> {
        return try {
            val lower = displayName.lowercase()
            val input = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("No se pudo abrir el archivo 3D."))
            input.use { stream ->
                val result = when {
                    lower.endsWith(".glb") -> parseGlb(stream, displayName, targetSizeMeters)
                    else -> parseObj(stream, displayName, targetSizeMeters)
                }
                Result.success(result)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load 3D model $displayName", e)
            Result.failure(e)
        }
    }

    /**
     * Parses Wavefront .OBJ text format supporting v, vn, vt, and triangle/quad/n-gon faces.
     */
    fun parseObj(
        inputStream: InputStream,
        displayName: String,
        targetSizeMeters: Float = 22f
    ): LoadedModelResult {
        val positions = ArrayList<FloatArray>(4096)
        val normals = ArrayList<FloatArray>(4096)
        val uvs = ArrayList<FloatArray>(4096)

        val outFloats = ArrayList<Float>(16384)
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        var curR = 0.88f; var curG = 0.91f; var curB = 0.96f

        val reader = BufferedReader(InputStreamReader(inputStream))
        var line: String?
        while (reader.readLine().also { line = it } != null) {
            val trimmed = line?.trim() ?: continue
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val parts = trimmed.split(Regex("\\s+"))
            when (parts[0]) {
                "v" -> if (parts.size >= 4) {
                    val x = parts[1].toFloatOrNull() ?: 0f
                    val y = parts[2].toFloatOrNull() ?: 0f
                    val z = parts[3].toFloatOrNull() ?: 0f
                    positions.add(floatArrayOf(x, y, z))
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                    if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
                }
                "vn" -> if (parts.size >= 4) {
                    normals.add(floatArrayOf(
                        parts[1].toFloatOrNull() ?: 0f,
                        parts[2].toFloatOrNull() ?: 1f,
                        parts[3].toFloatOrNull() ?: 0f
                    ))
                }
                "vt" -> if (parts.size >= 3) {
                    uvs.add(floatArrayOf(
                        parts[1].toFloatOrNull() ?: 0f,
                        parts[2].toFloatOrNull() ?: 0f
                    ))
                }
                "usemtl" -> {
                    val mat = parts.getOrNull(1)?.lowercase() ?: ""
                    when {
                        mat.contains("glass") || mat.contains("window") || mat.contains("cockpit") -> {
                            curR = 0.16f; curG = 0.34f; curB = 0.50f
                        }
                        mat.contains("tire") || mat.contains("wheel") || mat.contains("rubber") || mat.contains("black") -> {
                            curR = 0.14f; curG = 0.15f; curB = 0.18f
                        }
                        mat.contains("red") || mat.contains("accent") -> {
                            curR = 0.85f; curG = 0.24f; curB = 0.22f
                        }
                        mat.contains("blue") -> {
                            curR = 0.18f; curG = 0.48f; curB = 0.82f
                        }
                        mat.contains("orange") || mat.contains("yellow") -> {
                            curR = 0.96f; curG = 0.62f; curB = 0.16f
                        }
                        else -> {
                            curR = 0.88f; curG = 0.91f; curB = 0.96f
                        }
                    }
                }
                "f" -> if (parts.size >= 4 && outFloats.size / 12 < MAX_VERTICES_PER_MESH - 6) {
                    val faceVerts = ArrayList<IntArray>(parts.size - 1)
                    for (i in 1 until parts.size) {
                        val toks = parts[i].split("/")
                        val vi = resolveObjIndex(toks.getOrNull(0), positions.size)
                        val ti = resolveObjIndex(toks.getOrNull(1), uvs.size)
                        val ni = resolveObjIndex(toks.getOrNull(2), normals.size)
                        if (vi in positions.indices) {
                            faceVerts.add(intArrayOf(vi, ti, ni))
                        }
                    }
                    // Fan triangulate quads / n-gons
                    for (i in 1 until faceVerts.size - 1) {
                        val a = faceVerts[0]
                        val b = faceVerts[i]
                        val c = faceVerts[i + 1]
                        val pa = positions[a[0]]
                        val pb = positions[b[0]]
                        val pc = positions[c[0]]
                        val computedN = computeNormal(pa, pb, pc)
                        appendVertex(outFloats, pa, normals.getOrNull(a[2]) ?: computedN, uvs.getOrNull(a[1]), curR, curG, curB)
                        appendVertex(outFloats, pb, normals.getOrNull(b[2]) ?: computedN, uvs.getOrNull(b[1]), curR, curG, curB)
                        appendVertex(outFloats, pc, normals.getOrNull(c[2]) ?: computedN, uvs.getOrNull(c[1]), curR, curG, curB)
                    }
                }
            }
        }

        if (outFloats.isEmpty()) {
            throw IllegalArgumentException("El archivo OBJ no contiene caras válidas.")
        }

        val normalized = normalizeInterleavedMesh(outFloats.toFloatArray(), minX, maxX, minY, maxY, minZ, maxZ, targetSizeMeters)
        val vertexCount = normalized.size / 12
        return LoadedModelResult(
            mesh = GlMesh(normalized, vertexCount),
            displayName = displayName,
            triangleCount = vertexCount / 3,
            vertexCount = vertexCount,
            formatLabel = "OBJ"
        )
    }

    /**
     * Parses standard binary glTF 2.0 (.GLB) files (first mesh primitives with FLOAT VEC3 positions).
     */
    fun parseGlb(
        inputStream: InputStream,
        displayName: String,
        targetSizeMeters: Float = 22f
    ): LoadedModelResult {
        val bytes = inputStream.readBytes()
        if (bytes.size < 20) throw IllegalArgumentException("Archivo GLB inválido o demasiado pequeño.")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.getInt(0)
        if (magic != 0x46546C67) { // "glTF"
            throw IllegalArgumentException("Cabecera GLB inválida.")
        }

        var offset = 12
        var jsonChunk: String? = null
        var binChunk: ByteBuffer? = null

        while (offset + 8 <= bytes.size) {
            val chunkLen = buf.getInt(offset)
            val chunkType = buf.getInt(offset + 4)
            val dataStart = offset + 8
            if (chunkLen < 0 || dataStart + chunkLen > bytes.size) break
            when (chunkType) {
                0x4E4F534A -> jsonChunk = String(bytes, dataStart, chunkLen, Charsets.UTF_8)
                0x004E4942 -> {
                    binChunk = ByteBuffer.wrap(bytes, dataStart, chunkLen).slice().order(ByteOrder.LITTLE_ENDIAN)
                }
            }
            offset = dataStart + chunkLen
        }

        val jsonStr = jsonChunk ?: throw IllegalArgumentException("GLB sin chunk JSON.")
        val bin = binChunk ?: throw IllegalArgumentException("GLB sin chunk binario.")
        val root = JSONObject(jsonStr)
        val meshes = root.optJSONArray("meshes") ?: throw IllegalArgumentException("GLB sin mallas.")
        val accessors = root.getJSONArray("accessors")
        val bufferViews = root.getJSONArray("bufferViews")
        val materials = root.optJSONArray("materials")

        val outFloats = ArrayList<Float>(16384)
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

        for (mi in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(mi).optJSONArray("primitives") ?: continue
            for (pi in 0 until prims.length()) {
                if (outFloats.size / 12 >= MAX_VERTICES_PER_MESH - 6) break
                val prim = prims.getJSONObject(pi)
                val attrs = prim.optJSONObject("attributes") ?: continue
                if (!attrs.has("POSITION")) continue

                val posAcc = accessors.getJSONObject(attrs.getInt("POSITION"))
                val posArr = readVec3FloatAccessor(posAcc, bufferViews, bin)
                val normArr = if (attrs.has("NORMAL")) {
                    readVec3FloatAccessor(accessors.getJSONObject(attrs.getInt("NORMAL")), bufferViews, bin)
                } else null
                val uvArr = if (attrs.has("TEXCOORD_0")) {
                    readVec2FloatAccessor(accessors.getJSONObject(attrs.getInt("TEXCOORD_0")), bufferViews, bin)
                } else null

                val indices = if (prim.has("indices")) {
                    readIndexAccessor(accessors.getJSONObject(prim.getInt("indices")), bufferViews, bin)
                } else {
                    IntArray(posArr.size / 3) { it }
                }

                // Read material baseColorFactor if present
                var mr = 0.88f; var mg = 0.91f; var mb = 0.96f
                if (prim.has("material") && materials != null) {
                    val matIdx = prim.getInt("material")
                    if (matIdx in 0 until materials.length()) {
                        val pbr = materials.getJSONObject(matIdx).optJSONObject("pbrMetallicRoughness")
                        val col = pbr?.optJSONArray("baseColorFactor")
                        if (col != null && col.length() >= 3) {
                            mr = col.optDouble(0, 0.88).toFloat()
                            mg = col.optDouble(1, 0.91).toFloat()
                            mb = col.optDouble(2, 0.96).toFloat()
                        }
                    }
                }

                for (p in 0 until posArr.size step 3) {
                    val px = posArr[p]; val py = posArr[p + 1]; val pz = posArr[p + 2]
                    if (px < minX) minX = px; if (px > maxX) maxX = px
                    if (py < minY) minY = py; if (py > maxY) maxY = py
                    if (pz < minZ) minZ = pz; if (pz > maxZ) maxZ = pz
                }

                var t = 0
                while (t + 2 < indices.size && outFloats.size / 12 < MAX_VERTICES_PER_MESH - 3) {
                    val i0 = indices[t]; val i1 = indices[t + 1]; val i2 = indices[t + 2]
                    t += 3
                    if (i0 * 3 + 2 >= posArr.size || i1 * 3 + 2 >= posArr.size || i2 * 3 + 2 >= posArr.size) continue
                    val p0 = floatArrayOf(posArr[i0 * 3], posArr[i0 * 3 + 1], posArr[i0 * 3 + 2])
                    val p1 = floatArrayOf(posArr[i1 * 3], posArr[i1 * 3 + 1], posArr[i1 * 3 + 2])
                    val p2 = floatArrayOf(posArr[i2 * 3], posArr[i2 * 3 + 1], posArr[i2 * 3 + 2])
                    val fn = computeNormal(p0, p1, p2)

                    val n0 = normArr?.let { if (i0 * 3 + 2 < it.size) floatArrayOf(it[i0 * 3], it[i0 * 3 + 1], it[i0 * 3 + 2]) else null } ?: fn
                    val n1 = normArr?.let { if (i1 * 3 + 2 < it.size) floatArrayOf(it[i1 * 3], it[i1 * 3 + 1], it[i1 * 3 + 2]) else null } ?: fn
                    val n2 = normArr?.let { if (i2 * 3 + 2 < it.size) floatArrayOf(it[i2 * 3], it[i2 * 3 + 1], it[i2 * 3 + 2]) else null } ?: fn

                    val u0 = uvArr?.let { if (i0 * 2 + 1 < it.size) floatArrayOf(it[i0 * 2], it[i0 * 2 + 1]) else null }
                    val u1 = uvArr?.let { if (i1 * 2 + 1 < it.size) floatArrayOf(it[i1 * 2], it[i1 * 2 + 1]) else null }
                    val u2 = uvArr?.let { if (i2 * 2 + 1 < it.size) floatArrayOf(it[i2 * 2], it[i2 * 2 + 1]) else null }

                    appendVertex(outFloats, p0, n0, u0, mr, mg, mb)
                    appendVertex(outFloats, p1, n1, u1, mr, mg, mb)
                    appendVertex(outFloats, p2, n2, u2, mr, mg, mb)
                }
            }
        }

        if (outFloats.isEmpty()) {
            throw IllegalArgumentException("El archivo GLB no contiene primitivas triangulares compatibles.")
        }

        val normalized = normalizeInterleavedMesh(outFloats.toFloatArray(), minX, maxX, minY, maxY, minZ, maxZ, targetSizeMeters)
        val vertexCount = normalized.size / 12
        return LoadedModelResult(
            mesh = GlMesh(normalized, vertexCount),
            displayName = displayName,
            triangleCount = vertexCount / 3,
            vertexCount = vertexCount,
            formatLabel = "GLB"
        )
    }

    private fun readVec3FloatAccessor(acc: JSONObject, views: org.json.JSONArray, bin: ByteBuffer): FloatArray {
        val bv = views.getJSONObject(acc.getInt("bufferView"))
        val count = acc.getInt("count")
        val stride = bv.optInt("byteStride", 12).coerceAtLeast(12)
        val start = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val out = FloatArray(count * 3)
        for (i in 0 until count) {
            val base = start + i * stride
            if (base + 12 > bin.limit()) break
            out[i * 3] = bin.getFloat(base)
            out[i * 3 + 1] = bin.getFloat(base + 4)
            out[i * 3 + 2] = bin.getFloat(base + 8)
        }
        return out
    }

    private fun readVec2FloatAccessor(acc: JSONObject, views: org.json.JSONArray, bin: ByteBuffer): FloatArray {
        val bv = views.getJSONObject(acc.getInt("bufferView"))
        val count = acc.getInt("count")
        val stride = bv.optInt("byteStride", 8).coerceAtLeast(8)
        val start = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val out = FloatArray(count * 2)
        for (i in 0 until count) {
            val base = start + i * stride
            if (base + 8 > bin.limit()) break
            out[i * 2] = bin.getFloat(base)
            out[i * 2 + 1] = bin.getFloat(base + 4)
        }
        return out
    }

    private fun readIndexAccessor(acc: JSONObject, views: org.json.JSONArray, bin: ByteBuffer): IntArray {
        val bv = views.getJSONObject(acc.getInt("bufferView"))
        val count = acc.getInt("count")
        val compType = acc.getInt("componentType")
        val start = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val out = IntArray(count)
        when (compType) {
            5121 -> for (i in 0 until count) if (start + i < bin.limit()) out[i] = bin.get(start + i).toInt() and 0xFF
            5123 -> for (i in 0 until count) if (start + i * 2 + 2 <= bin.limit()) out[i] = bin.getShort(start + i * 2).toInt() and 0xFFFF
            5125 -> for (i in 0 until count) if (start + i * 4 + 4 <= bin.limit()) out[i] = bin.getInt(start + i * 4)
        }
        return out
    }

    private fun resolveObjIndex(token: String?, size: Int): Int {
        if (token.isNullOrEmpty()) return -1
        val raw = token.toIntOrNull() ?: return -1
        return if (raw > 0) raw - 1 else size + raw
    }

    private fun computeNormal(a: FloatArray, b: FloatArray, c: FloatArray): FloatArray {
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
        val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len
        return floatArrayOf(nx, ny, nz)
    }

    private fun appendVertex(
        out: ArrayList<Float>,
        p: FloatArray,
        n: FloatArray,
        uv: FloatArray?,
        r: Float,
        g: Float,
        b: Float
    ) {
        out.add(p[0]); out.add(p[1]); out.add(p[2])
        out.add(n[0]); out.add(n[1]); out.add(n[2])
        out.add(uv?.get(0) ?: 0f); out.add(uv?.get(1) ?: 0f)
        out.add(r); out.add(g); out.add(b); out.add(1f)
    }

    private fun normalizeInterleavedMesh(
        data: FloatArray,
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float,
        targetSizeMeters: Float
    ): FloatArray {
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val span = max(max(abs(maxX - minX), abs(maxY - minY)), abs(maxZ - minZ)).coerceAtLeast(1e-4f)
        val scale = targetSizeMeters / span
        val out = data.copyOf()
        var i = 0
        while (i < out.size) {
            out[i] = (out[i] - cx) * scale
            out[i + 1] = (out[i + 1] - cy) * scale
            out[i + 2] = (out[i + 2] - cz) * scale
            i += 12
        }
        return out
    }
}
