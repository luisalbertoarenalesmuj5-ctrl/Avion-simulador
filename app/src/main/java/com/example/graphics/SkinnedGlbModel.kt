package com.example.graphics

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt

/**
 * Lightweight glTF 2.0 skeletal animation & real-time CPU linear-blend skinning player.
 * Supports multi-primitive rigged characters with embedded PNG/JPEG textures and
 * Idle / Walk / Run LINEAR animation clips, outputting directly to the shared litShader
 * 12-float interleaved format [px, py, pz, nx, ny, nz, u, v, r, g, b, a].
 */
class SkinnedGlbModel private constructor(
    private val nodes: Array<NodeData>,
    private val rootNodes: IntArray,
    private val skins: Array<SkinData>,
    private val primitives: Array<SkinnedPrimitive>,
    private val animations: Map<String, AnimationClip>,
    private val textures: IntArray
) {
    private val localMats = Array(nodes.size) { FloatArray(16) }
    private val worldMats = Array(nodes.size) { FloatArray(16) }
    private val localT = Array(nodes.size) { FloatArray(3) }
    private val localR = Array(nodes.size) { FloatArray(4) }
    private val localS = Array(nodes.size) { FloatArray(3) }
    private val tmpRot = FloatArray(16)
    private val tmpMul = FloatArray(16)

    // Skinning palettes per skin
    private val skinMatrices = Array(skins.size) { si -> Array(skins[si].joints.size) { FloatArray(16) } }

    private var activeAnimName: String = if (animations.containsKey("Idle")) "Idle" else animations.keys.firstOrNull().orEmpty()
    private var animTime = 0f

    fun setAnimation(name: String, resetTime: Boolean = false) {
        if (!animations.containsKey(name)) return
        if (activeAnimName != name) {
            activeAnimName = name
            if (resetTime) animTime = 0f
        }
    }

    fun updateAnimation(dt: Float, animName: String = activeAnimName) {
        if (animations.containsKey(animName) && animName != activeAnimName) {
            activeAnimName = animName
            animTime = 0f
        }
        val clip = animations[activeAnimName]
        if (clip != null && clip.duration > 0.001f) {
            animTime = (animTime + dt) % clip.duration
        }
        evaluatePose(clip, animTime)
        skinAllPrimitives()
    }

    fun draw(
        aPos: Int,
        aNormal: Int,
        aUv: Int,
        aColor: Int,
        uUseTex: Int,
        uTex: Int,
        uSpec: Int,
        uFresnel: Int
    ) {
        val stride = 12 * 4
        for (prim in primitives) {
            val texId = if (prim.textureSlot in textures.indices) textures[prim.textureSlot] else 0
            if (texId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                GLES20.glUniform1i(uTex, 0)
                GLES20.glUniform1f(uUseTex, 1f)
            } else {
                GLES20.glUniform1f(uUseTex, 0f)
            }
            GLES20.glUniform1f(uSpec, prim.specular)
            GLES20.glUniform1f(uFresnel, prim.fresnel)

            val buf = prim.outputBuffer
            buf.position(0)
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, buf)
            GLES20.glEnableVertexAttribArray(aPos)
            if (aNormal >= 0) {
                buf.position(3)
                GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, stride, buf)
                GLES20.glEnableVertexAttribArray(aNormal)
            }
            if (aUv >= 0) {
                buf.position(6)
                GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, buf)
                GLES20.glEnableVertexAttribArray(aUv)
            }
            buf.position(8)
            GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, stride, buf)
            GLES20.glEnableVertexAttribArray(aColor)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.drawVertexCount)
        }
    }

    private fun evaluatePose(clip: AnimationClip?, t: Float) {
        for (i in nodes.indices) {
            val nd = nodes[i]
            localT[i][0] = nd.t[0]; localT[i][1] = nd.t[1]; localT[i][2] = nd.t[2]
            localR[i][0] = nd.r[0]; localR[i][1] = nd.r[1]; localR[i][2] = nd.r[2]; localR[i][3] = nd.r[3]
            localS[i][0] = nd.s[0]; localS[i][1] = nd.s[1]; localS[i][2] = nd.s[2]
        }

        if (clip != null) {
            for (ch in clip.channels) {
                val ni = ch.nodeIdx
                if (ni !in nodes.indices) continue
                when (ch.path) {
                    PATH_TRANSLATION -> sampleVec3(ch.times, ch.values, t, localT[ni])
                    PATH_SCALE -> sampleVec3(ch.times, ch.values, t, localS[ni])
                    PATH_ROTATION -> sampleQuat(ch.times, ch.values, t, localR[ni])
                }
            }
        }

        for (i in nodes.indices) {
            val m = localMats[i]
            Matrix.setIdentityM(m, 0)
            val tt = localT[i]
            Matrix.translateM(m, 0, tt[0], tt[1], tt[2])
            quatToMat(localR[i], tmpRot)
            Matrix.multiplyMM(tmpMul, 0, m, 0, tmpRot, 0)
            val ss = localS[i]
            Matrix.scaleM(tmpMul, 0, ss[0], ss[1], ss[2])
            System.arraycopy(tmpMul, 0, m, 0, 16)
        }

        val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        for (rn in rootNodes) {
            walkWorld(rn, identity)
        }

        for (si in skins.indices) {
            val skin = skins[si]
            val pal = skinMatrices[si]
            for (ji in skin.joints.indices) {
                val jointNode = skin.joints[ji]
                Matrix.multiplyMM(pal[ji], 0, worldMats[jointNode], 0, skin.inverseBindMatrices[ji], 0)
            }
        }
    }

    private fun walkWorld(nodeIdx: Int, parent: FloatArray) {
        Matrix.multiplyMM(worldMats[nodeIdx], 0, parent, 0, localMats[nodeIdx], 0)
        for (ch in nodes[nodeIdx].children) {
            walkWorld(ch, worldMats[nodeIdx])
        }
    }

    private fun skinAllPrimitives() {
        for (prim in primitives) {
            val pal = skinMatrices[prim.skinIdx]
            val vCount = prim.positions.size / 3
            val outPos = prim.skinnedPos
            val outNorm = prim.skinnedNorm
            val basePos = prim.positions
            val baseNorm = prim.normals
            val jIds = prim.joints
            val jWts = prim.weights

            for (v in 0 until vCount) {
                val px = basePos[v * 3]; val py = basePos[v * 3 + 1]; val pz = basePos[v * 3 + 2]
                val nx = baseNorm[v * 3]; val ny = baseNorm[v * 3 + 1]; val nz = baseNorm[v * 3 + 2]
                var spx = 0f; var spy = 0f; var spz = 0f
                var snx = 0f; var sny = 0f; var snz = 0f
                val jb = v * 4
                var wSum = 0f
                for (k in 0..3) {
                    val w = jWts[jb + k]
                    if (w <= 0.0001f) continue
                    val ji = jIds[jb + k]
                    if (ji !in pal.indices) continue
                    val m = pal[ji]
                    wSum += w
                    spx += w * (m[0] * px + m[4] * py + m[8] * pz + m[12])
                    spy += w * (m[1] * px + m[5] * py + m[9] * pz + m[13])
                    spz += w * (m[2] * px + m[6] * py + m[10] * pz + m[14])
                    snx += w * (m[0] * nx + m[4] * ny + m[8] * nz)
                    sny += w * (m[1] * nx + m[5] * ny + m[9] * nz)
                    snz += w * (m[2] * nx + m[6] * ny + m[10] * nz)
                }
                if (wSum < 0.0001f) {
                    spx = px; spy = py; spz = pz
                    snx = nx; sny = ny; snz = nz
                }
                val nLen = sqrt(snx * snx + sny * sny + snz * snz).coerceAtLeast(1e-5f)
                outPos[v * 3] = spx
                outPos[v * 3 + 1] = spy
                outPos[v * 3 + 2] = spz
                outNorm[v * 3] = snx / nLen
                outNorm[v * 3 + 1] = sny / nLen
                outNorm[v * 3 + 2] = snz / nLen
            }

            // Expand indexed triangles directly into the interleaved GPU buffer (zero-GC)
            val data = prim.interleavedScratch
            val idxs = prim.indices
            val uvs = prim.uvs
            val cr = prim.colorR; val cg = prim.colorG; val cb = prim.colorB
            var d = 0
            for (ii in idxs.indices) {
                val vi = idxs[ii]
                data[d++] = outPos[vi * 3]
                data[d++] = outPos[vi * 3 + 1]
                data[d++] = outPos[vi * 3 + 2]
                data[d++] = outNorm[vi * 3]
                data[d++] = outNorm[vi * 3 + 1]
                data[d++] = outNorm[vi * 3 + 2]
                data[d++] = uvs[vi * 2]
                data[d++] = uvs[vi * 2 + 1]
                data[d++] = cr
                data[d++] = cg
                data[d++] = cb
                data[d++] = 1f
            }
            prim.outputBuffer.position(0)
            prim.outputBuffer.put(data, 0, d)
            prim.outputBuffer.position(0)
        }
    }

    private fun sampleVec3(times: FloatArray, values: FloatArray, t: Float, out: FloatArray) {
        val count = times.size
        if (count == 0) return
        if (count == 1 || t <= times[0]) {
            out[0] = values[0]; out[1] = values[1]; out[2] = values[2]
            return
        }
        val last = count - 1
        if (t >= times[last]) {
            out[0] = values[last * 3]; out[1] = values[last * 3 + 1]; out[2] = values[last * 3 + 2]
            return
        }
        val idx = findSegment(times, t)
        val t0 = times[idx]; val t1 = times[idx + 1]
        val f = ((t - t0) / (t1 - t0).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        val i0 = idx * 3; val i1 = (idx + 1) * 3
        out[0] = values[i0] + (values[i1] - values[i0]) * f
        out[1] = values[i0 + 1] + (values[i1 + 1] - values[i0 + 1]) * f
        out[2] = values[i0 + 2] + (values[i1 + 2] - values[i0 + 2]) * f
    }

    private fun sampleQuat(times: FloatArray, values: FloatArray, t: Float, out: FloatArray) {
        val count = times.size
        if (count == 0) return
        if (count == 1 || t <= times[0]) {
            out[0] = values[0]; out[1] = values[1]; out[2] = values[2]; out[3] = values[3]
            return
        }
        val last = count - 1
        if (t >= times[last]) {
            out[0] = values[last * 4]; out[1] = values[last * 4 + 1]
            out[2] = values[last * 4 + 2]; out[3] = values[last * 4 + 3]
            return
        }
        val idx = findSegment(times, t)
        val t0 = times[idx]; val t1 = times[idx + 1]
        val f = ((t - t0) / (t1 - t0).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        val i0 = idx * 4; val i1 = (idx + 1) * 4
        val ax = values[i0]; val ay = values[i0 + 1]; val az = values[i0 + 2]; val aw = values[i0 + 3]
        var bx = values[i1]; var by = values[i1 + 1]; var bz = values[i1 + 2]; var bw = values[i1 + 3]
        var dot = ax * bx + ay * by + az * bz + aw * bw
        if (dot < 0f) {
            bx = -bx; by = -by; bz = -bz; bw = -bw
            dot = -dot
        }
        var rx = ax + (bx - ax) * f
        var ry = ay + (by - ay) * f
        var rz = az + (bz - az) * f
        var rw = aw + (bw - aw) * f
        val len = sqrt(rx * rx + ry * ry + rz * rz + rw * rw).coerceAtLeast(1e-6f)
        out[0] = rx / len; out[1] = ry / len; out[2] = rz / len; out[3] = rw / len
    }

    private fun findSegment(times: FloatArray, t: Float): Int {
        var lo = 0
        var hi = times.size - 2
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid + 1] < t) lo = mid + 1
            else if (times[mid] > t) hi = mid - 1
            else return mid
        }
        return lo.coerceIn(0, times.size - 2)
    }

    private fun quatToMat(q: FloatArray, m: FloatArray) {
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        m[0] = 1f - 2f * (yy + zz); m[1] = 2f * (xy + wz); m[2] = 2f * (xz - wy); m[3] = 0f
        m[4] = 2f * (xy - wz); m[5] = 1f - 2f * (xx + zz); m[6] = 2f * (yz + wx); m[7] = 0f
        m[8] = 2f * (xz + wy); m[9] = 2f * (yz - wx); m[10] = 1f - 2f * (xx + yy); m[11] = 0f
        m[12] = 0f; m[13] = 0f; m[14] = 0f; m[15] = 1f
    }

    private data class NodeData(
        val t: FloatArray,
        val r: FloatArray,
        val s: FloatArray,
        val children: IntArray
    )

    private data class SkinData(
        val joints: IntArray,
        val inverseBindMatrices: Array<FloatArray>
    )

    private class SkinnedPrimitive(
        val skinIdx: Int,
        val positions: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val joints: IntArray,
        val weights: FloatArray,
        val indices: IntArray,
        val textureSlot: Int,
        val colorR: Float,
        val colorG: Float,
        val colorB: Float,
        val specular: Float,
        val fresnel: Float
    ) {
        val drawVertexCount = indices.size
        val skinnedPos = FloatArray(positions.size)
        val skinnedNorm = FloatArray(normals.size)
        val interleavedScratch = FloatArray(drawVertexCount * 12)
        val outputBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(drawVertexCount * 12 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
    }

    private data class AnimChannel(
        val nodeIdx: Int,
        val path: Int,
        val times: FloatArray,
        val values: FloatArray
    )

    private data class AnimationClip(
        val name: String,
        val duration: Float,
        val channels: List<AnimChannel>
    )

    companion object {
        private const val TAG = "SkinnedGlbModel"
        private const val PATH_TRANSLATION = 0
        private const val PATH_ROTATION = 1
        private const val PATH_SCALE = 2

        fun loadFromAsset(context: Context, assetPath: String): SkinnedGlbModel? {
            return try {
                val bytes = context.assets.open(assetPath).use { it.readBytes() }
                if (bytes.size < 20) return null
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                if (buf.getInt(0) != 0x46546C67) return null

                var offset = 12
                var jsonChunk: String? = null
                var binChunk: ByteBuffer? = null
                var binBase = 0
                while (offset + 8 <= bytes.size) {
                    val len = buf.getInt(offset)
                    val type = buf.getInt(offset + 4)
                    val start = offset + 8
                    if (len < 0 || start + len > bytes.size) break
                    when (type) {
                        0x4E4F534A -> jsonChunk = String(bytes, start, len, Charsets.UTF_8)
                        0x004E4942 -> {
                            binBase = start
                            binChunk = ByteBuffer.wrap(bytes, start, len).slice().order(ByteOrder.LITTLE_ENDIAN)
                        }
                    }
                    offset = start + len
                }

                val root = JSONObject(jsonChunk ?: return null)
                val bin = binChunk ?: return null
                val accessors = root.getJSONArray("accessors")
                val views = root.getJSONArray("bufferViews")
                val jNodes = root.getJSONArray("nodes")
                val jSkins = root.getJSONArray("skins")
                val jMeshes = root.getJSONArray("meshes")
                val jMats = root.optJSONArray("materials")
                val jTex = root.optJSONArray("textures")
                val jImgs = root.optJSONArray("images")
                val jAnims = root.optJSONArray("animations")
                val scenes = root.optJSONArray("scenes")
                val sceneIdx = root.optInt("scene", 0)

                val nodes = Array(jNodes.length()) { i ->
                    val n = jNodes.getJSONObject(i)
                    val tArr = n.optJSONArray("translation")
                    val rArr = n.optJSONArray("rotation")
                    val sArr = n.optJSONArray("scale")
                    val cArr = n.optJSONArray("children")
                    NodeData(
                        t = floatArrayOf(
                            tArr?.optDouble(0, 0.0)?.toFloat() ?: 0f,
                            tArr?.optDouble(1, 0.0)?.toFloat() ?: 0f,
                            tArr?.optDouble(2, 0.0)?.toFloat() ?: 0f
                        ),
                        r = floatArrayOf(
                            rArr?.optDouble(0, 0.0)?.toFloat() ?: 0f,
                            rArr?.optDouble(1, 0.0)?.toFloat() ?: 0f,
                            rArr?.optDouble(2, 0.0)?.toFloat() ?: 0f,
                            rArr?.optDouble(3, 1.0)?.toFloat() ?: 1f
                        ),
                        s = floatArrayOf(
                            sArr?.optDouble(0, 1.0)?.toFloat() ?: 1f,
                            sArr?.optDouble(1, 1.0)?.toFloat() ?: 1f,
                            sArr?.optDouble(2, 1.0)?.toFloat() ?: 1f
                        ),
                        children = IntArray(cArr?.length() ?: 0) { ci -> cArr!!.getInt(ci) }
                    )
                }

                val rootArr = scenes?.optJSONObject(sceneIdx)?.optJSONArray("nodes")
                val rootNodes = if (rootArr != null) {
                    IntArray(rootArr.length()) { rootArr.getInt(it) }
                } else {
                    intArrayOf(0)
                }

                val skins = Array(jSkins.length()) { si ->
                    val sObj = jSkins.getJSONObject(si)
                    val jArr = sObj.getJSONArray("joints")
                    val joints = IntArray(jArr.length()) { jArr.getInt(it) }
                    val ibmAcc = accessors.getJSONObject(sObj.getInt("inverseBindMatrices"))
                    val rawIbm = readFloats(ibmAcc, views, bin, 16)
                    val ibms = Array(joints.size) { ji ->
                        FloatArray(16) { k -> rawIbm[ji * 16 + k] }
                    }
                    SkinData(joints, ibms)
                }

                // Upload unique material baseColorTextures
                val texIds = IntArray(jImgs?.length() ?: 0)
                if (jImgs != null) {
                    for (ii in 0 until jImgs.length()) {
                        val imgObj = jImgs.getJSONObject(ii)
                        val bvIdx = imgObj.optInt("bufferView", -1)
                        if (bvIdx in 0 until views.length()) {
                            val bv = views.getJSONObject(bvIdx)
                            val st = binBase + bv.optInt("byteOffset", 0)
                            val ln = bv.getInt("byteLength")
                            if (st + ln <= bytes.size && ln > 0) {
                                texIds[ii] = uploadTexture(bytes, st, ln)
                            }
                        }
                    }
                }

                val primList = ArrayList<SkinnedPrimitive>()
                for (ni in 0 until jNodes.length()) {
                    val n = jNodes.getJSONObject(ni)
                    if (!n.has("mesh") || !n.has("skin")) continue
                    val skinIdx = n.getInt("skin")
                    val mObj = jMeshes.getJSONObject(n.getInt("mesh"))
                    val prims = mObj.getJSONArray("primitives")
                    for (pi in 0 until prims.length()) {
                        val p = prims.getJSONObject(pi)
                        val attrs = p.getJSONObject("attributes")
                        if (!attrs.has("POSITION") || !attrs.has("JOINTS_0") || !attrs.has("WEIGHTS_0")) continue
                        val pos = readFloats(accessors.getJSONObject(attrs.getInt("POSITION")), views, bin, 3)
                        val vCount = pos.size / 3
                        val norm = if (attrs.has("NORMAL")) {
                            readFloats(accessors.getJSONObject(attrs.getInt("NORMAL")), views, bin, 3)
                        } else {
                            FloatArray(vCount * 3).also { for (i in 0 until vCount) it[i * 3 + 1] = 1f }
                        }
                        val uvs = if (attrs.has("TEXCOORD_0")) {
                            readFloats(accessors.getJSONObject(attrs.getInt("TEXCOORD_0")), views, bin, 2)
                        } else {
                            FloatArray(vCount * 2)
                        }
                        val joints = readJoints(accessors.getJSONObject(attrs.getInt("JOINTS_0")), views, bin)
                        val weights = readFloats(accessors.getJSONObject(attrs.getInt("WEIGHTS_0")), views, bin, 4)
                        val idxs = if (p.has("indices")) {
                            readIndices(accessors.getJSONObject(p.getInt("indices")), views, bin)
                        } else {
                            IntArray(vCount) { it }
                        }

                        var texSlot = -1
                        var cr = 1f; var cg = 1f; var cb = 1f
                        var spec = 0.28f; var fres = 0.22f
                        val matIdx = p.optInt("material", -1)
                        if (jMats != null && matIdx in 0 until jMats.length()) {
                            val mat = jMats.getJSONObject(matIdx)
                            val matName = mat.optString("name", "")
                            if (matName.contains("Visor", ignoreCase = true)) {
                                spec = 0.88f
                                fres = 0.56f
                            }
                            val pbr = mat.optJSONObject("pbrMetallicRoughness")
                            val cf = pbr?.optJSONArray("baseColorFactor")
                            if (cf != null && cf.length() >= 3) {
                                cr = cf.optDouble(0, 1.0).toFloat()
                                cg = cf.optDouble(1, 1.0).toFloat()
                                cb = cf.optDouble(2, 1.0).toFloat()
                            }
                            val bct = pbr?.optJSONObject("baseColorTexture")
                            if (bct != null && jTex != null) {
                                val ti = bct.optInt("index", -1)
                                if (ti in 0 until jTex.length()) {
                                    texSlot = jTex.getJSONObject(ti).optInt("source", -1)
                                }
                            }
                        }

                        primList.add(
                            SkinnedPrimitive(skinIdx, pos, norm, uvs, joints, weights, idxs, texSlot, cr, cg, cb, spec, fres)
                        )
                    }
                }

                val animMap = HashMap<String, AnimationClip>()
                if (jAnims != null) {
                    for (ai in 0 until jAnims.length()) {
                        val aObj = jAnims.getJSONObject(ai)
                        val name = aObj.optString("name", "Anim$ai")
                        val samplers = aObj.getJSONArray("samplers")
                        val channels = aObj.getJSONArray("channels")
                        var maxDur = 0f
                        val chList = ArrayList<AnimChannel>(channels.length())
                        for (ci in 0 until channels.length()) {
                            val cObj = channels.getJSONObject(ci)
                            val target = cObj.getJSONObject("target")
                            if (!target.has("node")) continue
                            val nodeIdx = target.getInt("node")
                            val path = when (target.getString("path")) {
                                "translation" -> PATH_TRANSLATION
                                "rotation" -> PATH_ROTATION
                                "scale" -> PATH_SCALE
                                else -> continue
                            }
                            val samp = samplers.getJSONObject(cObj.getInt("sampler"))
                            val times = readFloats(accessors.getJSONObject(samp.getInt("input")), views, bin, 1)
                            val comps = if (path == PATH_ROTATION) 4 else 3
                            val vals = readFloats(accessors.getJSONObject(samp.getInt("output")), views, bin, comps)
                            if (times.isNotEmpty() && times.last() > maxDur) maxDur = times.last()
                            chList.add(AnimChannel(nodeIdx, path, times, vals))
                        }
                        animMap[name] = AnimationClip(name, maxDur, chList)
                    }
                }

                if (primList.isEmpty()) return null
                SkinnedGlbModel(nodes, rootNodes, skins, primList.toTypedArray(), animMap, texIds).apply {
                    updateAnimation(0f, if (animMap.containsKey("Idle")) "Idle" else animMap.keys.firstOrNull().orEmpty())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load skinned GLB $assetPath", e)
                null
            }
        }

        private fun uploadTexture(bytes: ByteArray, offset: Int, len: Int): Int {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val bmp = BitmapFactory.decodeByteArray(bytes, offset, len, opts) ?: return 0
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            val id = ids[0]
            if (id == 0) {
                bmp.recycle()
                return 0
            }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            bmp.recycle()
            return id
        }

        private fun readFloats(acc: JSONObject, views: JSONArray, bin: ByteBuffer, components: Int): FloatArray {
            val bv = views.getJSONObject(acc.getInt("bufferView"))
            val count = acc.getInt("count")
            val elemSize = components * 4
            val stride = bv.optInt("byteStride", elemSize).coerceAtLeast(elemSize)
            val start = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = FloatArray(count * components)
            for (i in 0 until count) {
                val base = start + i * stride
                if (base + elemSize > bin.limit()) break
                for (c in 0 until components) {
                    out[i * components + c] = bin.getFloat(base + c * 4)
                }
            }
            return out
        }

        private fun readJoints(acc: JSONObject, views: JSONArray, bin: ByteBuffer): IntArray {
            val bv = views.getJSONObject(acc.getInt("bufferView"))
            val count = acc.getInt("count")
            val compType = acc.getInt("componentType")
            val start = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = IntArray(count * 4)
            when (compType) {
                5121 -> { // UNSIGNED_BYTE
                    val stride = bv.optInt("byteStride", 4).coerceAtLeast(4)
                    for (i in 0 until count) {
                        val base = start + i * stride
                        if (base + 4 > bin.limit()) break
                        for (c in 0..3) out[i * 4 + c] = bin.get(base + c).toInt() and 0xFF
                    }
                }
                5123 -> { // UNSIGNED_SHORT
                    val stride = bv.optInt("byteStride", 8).coerceAtLeast(8)
                    for (i in 0 until count) {
                        val base = start + i * stride
                        if (base + 8 > bin.limit()) break
                        for (c in 0..3) out[i * 4 + c] = bin.getShort(base + c * 2).toInt() and 0xFFFF
                    }
                }
            }
            return out
        }

        private fun readIndices(acc: JSONObject, views: JSONArray, bin: ByteBuffer): IntArray {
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
    }
}
