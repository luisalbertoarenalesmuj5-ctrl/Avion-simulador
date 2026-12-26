package com.example.graphics

import android.opengl.GLES20
import android.util.Log

/**
 * Compiles and manages OpenGL ES 2.0 shaders (compatible across every Android GPU & emulator).
 * Supports directional sunlight + hemisphere ambient + specular glint + atmospheric distance fog.
 */
class ShaderProgram(vertexSrc: String, fragmentSrc: String) {
    val programId: Int

    init {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        programId = GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            val status = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("ShaderProgram", "Link error: ${GLES20.glGetProgramInfoLog(prog)}")
            }
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
    }

    fun use() {
        GLES20.glUseProgram(programId)
    }

    fun attrib(name: String): Int = GLES20.glGetAttribLocation(programId, name)
    fun uniform(name: String): Int = GLES20.glGetUniformLocation(programId, name)

    fun dispose() {
        GLES20.glDeleteProgram(programId)
    }

    companion object {
        private fun compileShader(type: Int, src: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, src)
            GLES20.glCompileShader(id)
            val status = IntArray(1)
            GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("ShaderProgram", "Compile error: ${GLES20.glGetShaderInfoLog(id)}")
            }
            return id
        }

        const val LIT_VERT = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            attribute vec4 aColor;
            varying vec3 vNormal;
            varying vec3 vWorldPos;
            varying vec2 vUv;
            varying vec4 vColor;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = normalize(mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal);
                vUv = aUv;
                vColor = aColor;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        const val LIT_FRAG = """
            precision mediump float;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform vec3 uAmbientColor;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform vec3 uCamPos;
            uniform float uUseTexture;
            uniform sampler2D uTexture;
            uniform float uSpecular;
            uniform float uEmissive;
            uniform float uAlpha;
            varying vec3 vNormal;
            varying vec3 vWorldPos;
            varying vec2 vUv;
            varying vec4 vColor;
            void main() {
                vec4 baseCol = vColor;
                if (uUseTexture > 0.5) {
                    vec4 texCol = texture2D(uTexture, vUv);
                    baseCol = vec4(baseCol.rgb * texCol.rgb, baseCol.a * texCol.a);
                }
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uSunDir);
                float ndotl = max(dot(n, l), 0.0);
                float hemi = n.y * 0.3 + 0.7;
                vec3 viewDir = normalize(uCamPos - vWorldPos);
                vec3 halfDir = normalize(l + viewDir);
                float spec = pow(max(dot(n, halfDir), 0.0), 32.0) * uSpecular;

                vec3 lit = baseCol.rgb * (uAmbientColor * hemi + uSunColor * ndotl * 0.92) +
                           uSunColor * spec +
                           baseCol.rgb * uEmissive;

                float dist = length(uCamPos - vWorldPos);
                float fogFactor = clamp(exp(-pow(dist * uFogDensity, 1.5)), 0.0, 1.0);
                vec3 finalCol = mix(uFogColor, lit, fogFactor);
                gl_FragColor = vec4(finalCol, baseCol.a * uAlpha);
            }
        """

        const val SKY_VERT = """
            uniform mat4 uVp;
            attribute vec3 aPos;
            varying vec3 vDir;
            void main() {
                vDir = normalize(aPos);
                vec4 pos = uVp * vec4(aPos, 1.0);
                gl_Position = pos.xyww;
            }
        """

        const val SKY_FRAG = """
            precision mediump float;
            uniform vec3 uZenithColor;
            uniform vec3 uHorizonColor;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform float uNightAmount;
            varying vec3 vDir;
            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }
            void main() {
                vec3 d = normalize(vDir);
                float h = clamp(d.y, 0.0, 1.0);
                float band = pow(1.0 - h, 2.6);
                vec3 col = mix(uZenithColor, uHorizonColor, band);

                // Sun / moon glow & disc
                float sDot = max(dot(d, normalize(uSunDir)), 0.0);
                col += uSunColor * (pow(sDot, 16.0) * 0.28 + pow(sDot, 180.0) * 1.1);

                // Subtle night stars
                if (uNightAmount > 0.15 && d.y > 0.08) {
                    vec2 starUv = floor(d.xz / (d.y + 0.25) * 140.0);
                    float star = step(0.9965, hash(starUv));
                    col += vec3(0.92, 0.96, 1.0) * star * uNightAmount * smoothstep(0.08, 0.35, d.y);
                }

                // Below horizon fade
                if (d.y < 0.0) {
                    col = mix(uHorizonColor, uHorizonColor * 0.65, clamp(-d.y * 4.0, 0.0, 1.0));
                }
                gl_FragColor = vec4(col, 1.0);
            }
        """

        const val SIMPLE_VERT = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec4 aColor;
            varying vec4 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        const val SIMPLE_FRAG = """
            precision mediump float;
            varying vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """
    }
}
