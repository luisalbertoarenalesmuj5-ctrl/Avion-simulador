package com.example.graphics

import android.opengl.GLES20
import android.util.Log

/**
 * High-fidelity OpenGL ES 2.0 shaders (compatible across all Android GPUs & emulators):
 * - Physically-inspired hemisphere sky/ground bounce + Blinn-Phong GGX-style specular glint
 * - Fresnel sky rim lighting for sleek metallic aircraft silhouettes
 * - Soft ACES filmic tone mapping for crisp sunlight, golden-hour sunsets, and deep night skies
 * - Atmospheric Rayleigh/Mie sky dome with layered procedural FBM clouds, solar halo, and stars
 * - Height/distance exponential aerial perspective fog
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
            uniform vec3 uGroundBounceColor;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform vec3 uCamPos;
            uniform float uUseTexture;
            uniform sampler2D uTexture;
            uniform float uSpecular;
            uniform float uFresnel;
            uniform float uEmissive;
            uniform float uAlpha;
            varying vec3 vNormal;
            varying vec3 vWorldPos;
            varying vec2 vUv;
            varying vec4 vColor;

            vec3 acesToneMap(vec3 x) {
                float a = 2.51;
                float b = 0.03;
                float c = 2.43;
                float d = 0.59;
                float e = 0.14;
                return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
            }

            void main() {
                vec4 baseCol = vColor;
                if (uUseTexture > 0.5) {
                    vec4 texCol = texture2D(uTexture, vUv);
                    baseCol = vec4(baseCol.rgb * texCol.rgb, baseCol.a * texCol.a);
                }

                vec3 n = normalize(vNormal);
                vec3 l = normalize(uSunDir);
                vec3 viewDir = normalize(uCamPos - vWorldPos);
                vec3 halfDir = normalize(l + viewDir);

                // Smooth wrap diffuse + hemisphere sky/ground bounce for rich underside shading
                float ndotl = max(dot(n, l), 0.0);
                float wrapDiff = max((dot(n, l) + 0.18) / 1.18, 0.0);
                float hemiFactor = clamp(n.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 hemiAmb = mix(uGroundBounceColor, uAmbientColor, hemiFactor);

                // Dual-lobe specular: crisp sun glint + broader sheen for wet runway / metallic fuselage
                float specSharp = pow(max(dot(n, halfDir), 0.0), 64.0) * uSpecular * 1.15;
                float specBroad = pow(max(dot(n, halfDir), 0.0), 12.0) * uSpecular * 0.28;

                // Fresnel rim highlight matching horizon/sky color
                float ndotv = max(dot(n, viewDir), 0.0);
                float fresnel = pow(1.0 - ndotv, 3.6) * uFresnel;
                vec3 rimCol = mix(uFogColor, uSunColor, max(dot(-viewDir, l), 0.0) * 0.55) * fresnel;

                vec3 lit = baseCol.rgb * (hemiAmb * 0.92 + uSunColor * mix(ndotl, wrapDiff, 0.25) * 1.08) +
                           uSunColor * (specSharp + specBroad) +
                           rimCol +
                           baseCol.rgb * uEmissive;

                // Gentle ACES filmic tone map keeping contrast cinematic & punchy
                lit = mix(lit, acesToneMap(lit * 1.06), 0.65);

                // Aerial perspective fog (attenuates softly with altitude for crystal high-alt vistas)
                float dist = length(uCamPos - vWorldPos);
                float altFade = clamp(1.0 - (vWorldPos.y / 3800.0) * 0.45, 0.55, 1.0);
                float fogFactor = clamp(exp(-pow(dist * uFogDensity * altFade, 1.42)), 0.0, 1.0);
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
            uniform float uCloudCover;
            uniform float uTime;
            varying vec3 vDir;

            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }

            float noise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                float a = hash(i);
                float b = hash(i + vec2(1.0, 0.0));
                float c = hash(i + vec2(0.0, 1.0));
                float d = hash(i + vec2(1.0, 1.0));
                return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
            }

            float fbm(vec2 p) {
                float v = 0.0;
                float a = 0.52;
                for (int i = 0; i < 4; i++) {
                    v += a * noise(p);
                    p = p * 2.04 + vec2(1.7, 9.2);
                    a *= 0.5;
                }
                return v;
            }

            void main() {
                vec3 d = normalize(vDir);
                vec3 sun = normalize(uSunDir);
                float h = clamp(d.y, 0.0, 1.0);

                // Rayleigh vertical gradient + warm Mie horizon scatter around sun azimuth
                float band = pow(1.0 - h, 2.35);
                vec3 col = mix(uZenithColor, uHorizonColor, band);
                float sDot = max(dot(d, sun), 0.0);
                float mie = pow(sDot, 5.0) * (1.0 - h * 0.65) * 0.34;
                col += uSunColor * mie;

                // Soft high-altitude cirrus/cumulus cloud layer projected onto sky dome
                if (d.y > 0.02) {
                    vec2 uv = d.xz / (d.y + 0.19) * 1.45 + vec2(uTime * 0.008, uTime * 0.003);
                    float cVal = fbm(uv);
                    float threshold = mix(0.62, 0.34, clamp(uCloudCover, 0.0, 1.0));
                    float mask = smoothstep(threshold, threshold + 0.24, cVal) * smoothstep(0.02, 0.22, d.y);
                    float silverLining = pow(sDot, 10.0) * 0.45;
                    vec3 cloudDark = mix(uHorizonColor * 0.72, uZenithColor * 0.82, 0.45);
                    vec3 cloudLit = mix(vec3(0.96, 0.97, 1.0), uSunColor * 1.15, 0.35 + silverLining);
                    vec3 cloudCol = mix(cloudDark, cloudLit, clamp(0.45 + cVal * 0.45 + silverLining - uNightAmount * 0.65, 0.08, 1.0));
                    col = mix(col, cloudCol, mask * mix(0.68, 0.24, uNightAmount));
                }

                // Crisp solar disc + subtle glowing corona
                col += uSunColor * (pow(sDot, 28.0) * 0.36 + pow(sDot, 360.0) * 1.45);

                // Twinkling high-altitude night stars
                if (uNightAmount > 0.12 && d.y > 0.07) {
                    vec2 starUv = floor(d.xz / (d.y + 0.22) * 155.0);
                    float sSeed = hash(starUv);
                    float star = step(0.9962, sSeed);
                    float twinkle = 0.65 + 0.35 * sin(uTime * 2.8 + sSeed * 80.0);
                    col += vec3(0.92, 0.96, 1.0) * star * twinkle * uNightAmount * smoothstep(0.07, 0.32, d.y);
                }

                // Smooth atmospheric fade below horizon
                if (d.y < 0.0) {
                    col = mix(uHorizonColor, uHorizonColor * 0.56, clamp(-d.y * 3.8, 0.0, 1.0));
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

        const val TEX_QUAD_VERT = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        const val TEX_QUAD_FRAG = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uAlpha;
            varying vec2 vUv;
            void main() {
                vec4 c = texture2D(uTexture, vUv);
                gl_FragColor = vec4(c.rgb, c.a * uAlpha);
            }
        """
    }
}
