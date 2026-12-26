package com.example.graphics

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class GlSubMesh(
    val mesh: GlMesh,
    val textureBytes: ByteArray? = null,
    val glTextureId: Int = 0
)

data class LoadedGlbModel(
    val subMeshes: List<GlSubMesh>,
    val displayName: String,
    val triangleCount: Int,
    val groundClearanceY: Float
)

data class BundledAssetSpec(
    val assetPath: String,
    val yawOffsetDeg: Float,
    val targetSpanMeters: Float
)

/**
 * Registry of real external 3D .GLB models bundled inside app/src/main/assets/models/:
 * - a320.glb, a350.glb, a380.glb, b737.glb, b787.glb, evtol.glb, drone.glb: amvlab/aircraft-models (CC BY 4.0)
 * - cesium_air.glb, truck.glb, balloon.glb, wood_tower.glb: CesiumGS/cesium SampleData (Apache 2.0)
 * - f15.glb: PolyDucky via sdrangel-3d-models (CC BY 4.0)
 * - helicopter.glb: Gigantic Burger via sdrangel-3d-models (CC BY 4.0)
 * - pilot_human.glb: three.js / Mixamo Soldier animated character (MIT)
 */
object Bundled3DAssets {
    val parkedAirlinerA320 = BundledAssetSpec("models/a320.glb", yawOffsetDeg = 90f, targetSpanMeters = 34f)
    val parkedAirlinerB787 = BundledAssetSpec("models/b787.glb", yawOffsetDeg = 90f, targetSpanMeters = 42f)
    val parkedHelicopter = BundledAssetSpec("models/helicopter.glb", yawOffsetDeg = 180f, targetSpanMeters = 19.5f)
    val parkedEvtol = BundledAssetSpec("models/evtol.glb", yawOffsetDeg = 90f, targetSpanMeters = 9.5f)
    val patrolDrone = BundledAssetSpec("models/drone.glb", yawOffsetDeg = 0f, targetSpanMeters = 3.6f)
    val hotAirBalloon = BundledAssetSpec("models/balloon.glb", yawOffsetDeg = 0f, targetSpanMeters = 24f)
    val lookoutTower = BundledAssetSpec("models/wood_tower.glb", yawOffsetDeg = 0f, targetSpanMeters = 20f)
    val airportServiceTruck = BundledAssetSpec("models/truck.glb", yawOffsetDeg = 0f, targetSpanMeters = 6.2f)
    const val PILOT_HUMAN_ASSET = "models/pilot_human.glb"

    fun aircraftAssetForId(aircraftId: String): BundledAssetSpec? = when (aircraftId) {
        "c172_skyhawk" -> BundledAssetSpec("models/cesium_air.glb", yawOffsetDeg = 180f, targetSpanMeters = 13.0f)
        "f15_eagle" -> BundledAssetSpec("models/f15.glb", yawOffsetDeg = 180f, targetSpanMeters = 19.4f)
        "at76_regional" -> BundledAssetSpec("models/a320.glb", yawOffsetDeg = 90f, targetSpanMeters = 28.0f)
        "b738_commercial" -> BundledAssetSpec("models/b737.glb", yawOffsetDeg = 90f, targetSpanMeters = 35.8f)
        "g650_private" -> BundledAssetSpec("models/a350.glb", yawOffsetDeg = 90f, targetSpanMeters = 32.0f)
        "b74f_cargo" -> BundledAssetSpec("models/a380.glb", yawOffsetDeg = 90f, targetSpanMeters = 62.0f)
        else -> null
    }
}

/**
 * Lightweight, zero-dependency glTF 2.0 (.GLB) loader for OpenGL ES 2.0.
 * Applies full glTF scene graph node transforms (matrix / TRS quaternions),
 * extracts embedded PNG/JPEG baseColorTextures, normalizes scale/orientation,
 * and uploads GPU textures inside the active GL context.
 */
object ModelLoader {

    private const val TAG = "ModelLoader"
    private const val MAX_VERTICES_PER_PRIM = 100_000

    fun loadGlbFromAsset(
        context: Context,
        spec: BundledAssetSpec,
        alignBottomToZero: Boolean = true
    ): LoadedGlbModel? {
        return try {
            context.assets.open(spec.assetPath).use { stream ->
                val raw = parseGlb(
                    inputStream = stream,
                    displayName = spec.assetPath.substringAfterLast('/'),
                    yawOffsetDeg = spec.yawOffsetDeg,
                    targetSpanMeters = spec.targetSpanMeters,
                    alignBottomToZero = alignBottomToZero
                )
                val uploadedSubs = raw.subMeshes.map { sub ->
                    val texId = sub.textureBytes?.let { uploadTexture(it) } ?: 0
                    sub.copy(textureBytes = null, glTextureId = texId)
                }
                raw.copy(subMeshes = uploadedSubs)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load bundled GLB ${spec.assetPath}", e)
            null
        }
    }

    private fun uploadTexture(bytes: ByteArray): Int {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return 0
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (texId == 0) {
            bitmap.recycle()
            return 0
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bitmap.recycle()
        return texId
    }

    private data class RawPrimData(
        val interleaved: FloatArray,
        val textureBytes: ByteArray?
    )

    fun parseGlb(
        inputStream: InputStream,
        displayName: String,
        yawOffsetDeg: Float,
        targetSpanMeters: Float,
        alignBottomToZero: Boolean
    ): LoadedGlbModel {
        val bytes = inputStream.readBytes()
        if (bytes.size < 20) throw IllegalArgumentException("Invalid GLB file size.")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getInt(0) != 0x46546C67) throw IllegalArgumentException("Invalid GLB header.")

        var offset = 12
        var jsonChunk: String? = null
        var binChunk: ByteBuffer? = null
        var binBaseOffset = 0
        while (offset + 8 <= bytes.size) {
            val chunkLen = buf.getInt(offset)
            val chunkType = buf.getInt(offset + 4)
            val dataStart = offset + 8
            if (chunkLen < 0 || dataStart + chunkLen > bytes.size) break
            when (chunkType) {
                0x4E4F534A -> jsonChunk = String(bytes, dataStart, chunkLen, Charsets.UTF_8)
                0x004E4942 -> {
                    binBaseOffset = dataStart
                    binChunk = ByteBuffer.wrap(bytes, dataStart, chunkLen).slice().order(ByteOrder.LITTLE_ENDIAN)
                }
            }
            offset = dataStart + chunkLen
        }

        val root = JSONObject(jsonChunk ?: throw IllegalArgumentException("GLB missing JSON chunk."))
        val bin = binChunk ?: throw IllegalArgumentException("GLB missing BIN chunk.")
        val accessors = root.getJSONArray("accessors")
        val bufferViews = root.getJSONArray("bufferViews")
        val meshes = root.getJSONArray("meshes")
        val nodes = root.optJSONArray("nodes")
        val materials = root.optJSONArray("materials")
        val textures = root.optJSONArray("textures")
        val images = root.optJSONArray("images")
        val scenes = root.optJSONArray("scenes")
        val defaultSceneIdx = root.optInt("scene", 0)

        // Pre-extract embedded texture bytes by image index
        val imageBytesCache = HashMap<Int, ByteArray>()
        fun getTextureBytesForMaterial(matIdx: Int): ByteArray? {
            if (materials == null || textures == null || images == null) return null
            if (matIdx !in 0 until materials.length()) return null
            val pbr = materials.getJSONObject(matIdx).optJSONObject("pbrMetallicRoughness") ?: return null
            val texInfo = pbr.optJSONObject("baseColorTexture") ?: return null
            val texIdx = texInfo.optInt("index", -1)
            if (texIdx !in 0 until textures.length()) return null
            val imgIdx = textures.getJSONObject(texIdx).optInt("source", -1)
            if (imgIdx !in 0 until images.length()) return null
            imageBytesCache[imgIdx]?.let { return it }
            val imgObj = images.getJSONObject(imgIdx)
            val bvIdx = imgObj.optInt("bufferView", -1)
            if (bvIdx !in 0 until bufferViews.length()) return null
            val bv = bufferViews.getJSONObject(bvIdx)
            val start = binBaseOffset + bv.optInt("byteOffset", 0)
            val len = bv.getInt("byteLength")
            if (start + len > bytes.size || len <= 0) return null
            val copy = bytes.copyOfRange(start, start + len)
            imageBytesCache[imgIdx] = copy
            return copy
        }

        val rawPrims = ArrayList<RawPrimData>()
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

        val yawRad = yawOffsetDeg * (Math.PI / 180.0)
        val yawCos = cos(yawRad).toFloat()
        val yawSin = sin(yawRad).toFloat()

        fun addMeshWithTransform(meshIdx: Int, worldMat: FloatArray) {
            if (meshIdx !in 0 until meshes.length()) return
            val prims = meshes.getJSONObject(meshIdx).optJSONArray("primitives") ?: return
            for (pi in 0 until prims.length()) {
                val prim = prims.getJSONObject(pi)
                val attrs = prim.optJSONObject("attributes") ?: continue
                if (!attrs.has("POSITION")) continue

                val posArr = readVec3FloatAccessor(accessors.getJSONObject(attrs.getInt("POSITION")), bufferViews, bin)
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

                val matIdx = prim.optInt("material", -1)
                val texBytes = getTextureBytesForMaterial(matIdx)
                var cr = 1f; var cg = 1f; var cb = 1f
                if (matIdx in 0 until (materials?.length() ?: 0)) {
                    val pbr = materials!!.getJSONObject(matIdx).optJSONObject("pbrMetallicRoughness")
                    val col = pbr?.optJSONArray("baseColorFactor")
                    if (col != null && col.length() >= 3) {
                        cr = col.optDouble(0, 1.0).toFloat()
                        cg = col.optDouble(1, 1.0).toFloat()
                        cb = col.optDouble(2, 1.0).toFloat()
                    }
                }

                val out = ArrayList<Float>(indices.size * 12)
                val pVec = FloatArray(4)
                val tp = FloatArray(4)
                val nVec = FloatArray(4)
                val tn = FloatArray(4)

                var t = 0
                while (t + 2 < indices.size && out.size / 12 < MAX_VERTICES_PER_PRIM - 3) {
                    val i0 = indices[t]; val i1 = indices[t + 1]; val i2 = indices[t + 2]
                    t += 3
                    if (i0 * 3 + 2 >= posArr.size || i1 * 3 + 2 >= posArr.size || i2 * 3 + 2 >= posArr.size) continue

                    val wp = Array(3) { k ->
                        val idx = when (k) { 0 -> i0; 1 -> i1; else -> i2 }
                        pVec[0] = posArr[idx * 3]; pVec[1] = posArr[idx * 3 + 1]; pVec[2] = posArr[idx * 3 + 2]; pVec[3] = 1f
                        Matrix.multiplyMV(tp, 0, worldMat, 0, pVec, 0)
                        // Apply yaw correction around +Y so aircraft nose aligns with -Z
                        val rx = tp[0] * yawCos + tp[2] * yawSin
                        val ry = tp[1]
                        val rz = -tp[0] * yawSin + tp[2] * yawCos
                        if (rx < minX) minX = rx; if (rx > maxX) maxX = rx
                        if (ry < minY) minY = ry; if (ry > maxY) maxY = ry
                        if (rz < minZ) minZ = rz; if (rz > maxZ) maxZ = rz
                        floatArrayOf(rx, ry, rz)
                    }

                    val fn = computeNormal(wp[0], wp[1], wp[2])
                    for (k in 0..2) {
                        val idx = when (k) { 0 -> i0; 1 -> i1; else -> i2 }
                        val nx: Float; val ny: Float; val nz: Float
                        if (normArr != null && idx * 3 + 2 < normArr.size) {
                            nVec[0] = normArr[idx * 3]; nVec[1] = normArr[idx * 3 + 1]; nVec[2] = normArr[idx * 3 + 2]; nVec[3] = 0f
                            Matrix.multiplyMV(tn, 0, worldMat, 0, nVec, 0)
                            val rnx = tn[0] * yawCos + tn[2] * yawSin
                            val rny = tn[1]
                            val rnz = -tn[0] * yawSin + tn[2] * yawCos
                            val len = sqrt(rnx * rnx + rny * rny + rnz * rnz).coerceAtLeast(1e-5f)
                            nx = rnx / len; ny = rny / len; nz = rnz / len
                        } else {
                            nx = fn[0]; ny = fn[1]; nz = fn[2]
                        }
                        val u = if (uvArr != null && idx * 2 + 1 < uvArr.size) uvArr[idx * 2] else 0f
                        val v = if (uvArr != null && idx * 2 + 1 < uvArr.size) uvArr[idx * 2 + 1] else 0f
                        out.add(wp[k][0]); out.add(wp[k][1]); out.add(wp[k][2])
                        out.add(nx); out.add(ny); out.add(nz)
                        out.add(u); out.add(v)
                        out.add(cr); out.add(cg); out.add(cb); out.add(1f)
                    }
                }
                if (out.isNotEmpty()) {
                    rawPrims.add(RawPrimData(out.toFloatArray(), texBytes))
                }
            }
        }

        fun walkNode(nodeIdx: Int, parentMat: FloatArray) {
            if (nodes == null || nodeIdx !in 0 until nodes.length()) return
            val node = nodes.getJSONObject(nodeIdx)
            val localMat = buildNodeMatrix(node)
            val worldMat = FloatArray(16)
            Matrix.multiplyMM(worldMat, 0, parentMat, 0, localMat, 0)
            if (node.has("mesh")) {
                addMeshWithTransform(node.getInt("mesh"), worldMat)
            }
            val children = node.optJSONArray("children")
            if (children != null) {
                for (ci in 0 until children.length()) {
                    walkNode(children.getInt(ci), worldMat)
                }
            }
        }

        val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        val rootNodes = scenes?.optJSONObject(defaultSceneIdx)?.optJSONArray("nodes")
        if (rootNodes != null && nodes != null) {
            for (ri in 0 until rootNodes.length()) {
                walkNode(rootNodes.getInt(ri), identity)
            }
        } else if (nodes != null && nodes.length() > 0) {
            for (ni in 0 until nodes.length()) {
                walkNode(ni, identity)
            }
        } else {
            for (mi in 0 until meshes.length()) {
                addMeshWithTransform(mi, identity)
            }
        }

        if (rawPrims.isEmpty()) {
            throw IllegalArgumentException("GLB contains no valid mesh primitives.")
        }

        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val horizSpan = max(abs(maxX - minX), abs(maxZ - minZ)).coerceAtLeast(1e-4f)
        val scale = targetSpanMeters / horizSpan
        val cyOffset = if (alignBottomToZero) minY else (minY + maxY) * 0.5f

        var totalTris = 0
        val subMeshes = rawPrims.map { rp ->
            val data = rp.interleaved
            var i = 0
            while (i < data.size) {
                data[i] = (data[i] - cx) * scale
                data[i + 1] = (data[i + 1] - cyOffset) * scale
                data[i + 2] = (data[i + 2] - cz) * scale
                i += 12
            }
            val vCount = data.size / 12
            totalTris += vCount / 3
            GlSubMesh(GlMesh(data, vCount), rp.textureBytes)
        }

        val groundClearance = if (alignBottomToZero) 0f else ((maxY - minY) * 0.5f * scale)
        return LoadedGlbModel(
            subMeshes = subMeshes,
            displayName = displayName,
            triangleCount = totalTris,
            groundClearanceY = groundClearance
        )
    }

    private fun buildNodeMatrix(node: JSONObject): FloatArray {
        val m = FloatArray(16)
        if (node.has("matrix")) {
            val arr = node.getJSONArray("matrix")
            for (i in 0 until 16) m[i] = arr.optDouble(i, if (i % 5 == 0) 1.0 else 0.0).toFloat()
            return m
        }
        Matrix.setIdentityM(m, 0)
        val t = node.optJSONArray("translation")
        if (t != null && t.length() >= 3) {
            Matrix.translateM(m, 0, t.getDouble(0).toFloat(), t.getDouble(1).toFloat(), t.getDouble(2).toFloat())
        }
        val r = node.optJSONArray("rotation")
        if (r != null && r.length() >= 4) {
            val rotMat = quatToMatrix(
                r.getDouble(0).toFloat(),
                r.getDouble(1).toFloat(),
                r.getDouble(2).toFloat(),
                r.getDouble(3).toFloat()
            )
            val tmp = FloatArray(16)
            Matrix.multiplyMM(tmp, 0, m, 0, rotMat, 0)
            System.arraycopy(tmp, 0, m, 0, 16)
        }
        val s = node.optJSONArray("scale")
        if (s != null && s.length() >= 3) {
            Matrix.scaleM(m, 0, s.getDouble(0).toFloat(), s.getDouble(1).toFloat(), s.getDouble(2).toFloat())
        }
        return m
    }

    private fun quatToMatrix(x: Float, y: Float, z: Float, w: Float): FloatArray {
        val m = FloatArray(16)
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        m[0] = 1f - 2f * (yy + zz)
        m[1] = 2f * (xy + wz)
        m[2] = 2f * (xz - wy)
        m[3] = 0f
        m[4] = 2f * (xy - wz)
        m[5] = 1f - 2f * (xx + zz)
        m[6] = 2f * (yz + wx)
        m[7] = 0f
        m[8] = 2f * (xz + wy)
        m[9] = 2f * (yz - wx)
        m[10] = 1f - 2f * (xx + yy)
        m[11] = 0f
        m[12] = 0f; m[13] = 0f; m[14] = 0f; m[15] = 1f
        return m
    }

    private fun readVec3FloatAccessor(acc: JSONObject, views: JSONArray, bin: ByteBuffer): FloatArray {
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

    private fun readVec2FloatAccessor(acc: JSONObject, views: JSONArray, bin: ByteBuffer): FloatArray {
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

    private fun readIndexAccessor(acc: JSONObject, views: JSONArray, bin: ByteBuffer): IntArray {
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
}
