package com.example.filters

object CinemaShaders {
    const val VERTEX_SHADER = """
        attribute vec4 aPosition;
        attribute vec4 aTexCoord;
        uniform mat4 uMvpMatrix;
        uniform mat4 uTexMatrix;
        varying vec2 vTexCoord;
        varying vec2 vScreenUv;

        void main() {
            gl_Position = uMvpMatrix * aPosition;
            vTexCoord = (uTexMatrix * aTexCoord).xy;
            vScreenUv = aTexCoord.xy;
        }
    """

    const val FRAGMENT_SHADER = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;

        varying vec2 vTexCoord;
        varying vec2 vScreenUv;

        uniform samplerExternalOES uCameraTex;
        uniform sampler2D uMaskTex;
        uniform vec2 uTexelSize;

        // Cinematic color grading uniforms
        uniform float uIntensity;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uTemperature;
        uniform float uTint;
        uniform float uHighlights;
        uniform float uShadows;
        uniform float uFade;
        uniform float uSharpness;
        uniform float uMonochrome;
        uniform vec3 uShadowTint;
        uniform vec3 uHighlightTint;

        // LOG / Flat & Monitoring LUT uniforms
        uniform float uLogEnabled;
        uniform float uLogMonitorLut;
        uniform float uIsPreview;

        // Pro monitoring overlays (preview only)
        uniform float uZebraEnabled;
        uniform float uPeakingEnabled;
        uniform float uTimeSec;

        // AI Cinematic Portrait Bokeh uniforms
        uniform float uBokehEnabled;
        uniform float uBokehRadius;
        uniform float uBokehEdgeRefine;
        uniform int uBokehStyle;
        uniform float uMaskMirrorX;

        const vec3 LUMA_WEIGHTS = vec3(0.2126, 0.7152, 0.0722);

        float getLuma(vec3 c) {
            return dot(c, LUMA_WEIGHTS);
        }

        // Smooth logarithmic shoulder & lifted toe for Flat / Log-Style profile
        vec3 applyFlatLogStyle(vec3 c) {
            // Compress highlights smoothly using log curve while preserving shadow detail
            vec3 lifted = c * 0.86 + 0.07;
            vec3 logMapped = log2(1.0 + lifted * 5.2) / log2(6.2);
            // Reduce contrast gently around mid-grey
            vec3 flatContrast = mix(vec3(0.46), logMapped, 0.80);
            // Neutralize saturation slightly without clipping skin tones
            float l = getLuma(flatContrast);
            return clamp(mix(vec3(l), flatContrast, 0.76), 0.04, 0.96);
        }

        // Monitoring Rec.709 LUT applied on top of Flat/Log-Style for preview ONLY
        vec3 applyRec709MonitorLut(vec3 logColor) {
            // Inverse lift + gentle filmic S-curve for natural on-set monitoring
            vec3 norm = clamp((logColor - 0.05) / 0.90, 0.0, 1.0);
            vec3 sCurve = norm * norm * (3.0 - 2.0 * norm);
            vec3 balanced = mix(norm, sCurve, 0.58);
            float l = getLuma(balanced);
            return clamp(mix(vec3(l), balanced, 1.24), 0.0, 1.0);
        }

        vec3 sampleCinematicBokeh(vec2 uv, vec3 centerColor) {
            vec2 maskUv = vec2(mix(vScreenUv.x, 1.0 - vScreenUv.x, uMaskMirrorX), 1.0 - vScreenUv.y);
            float rawMask = texture2D(uMaskTex, maskUv).r;

            // Guided edge refinement: smooth transition around hair/ear/hand boundary
            float edgeLow = mix(0.22, 0.36, uBokehEdgeRefine);
            float edgeHigh = mix(0.72, 0.86, uBokehEdgeRefine);
            float subjectAlpha = smoothstep(edgeLow, edgeHigh, rawMask);

            if (subjectAlpha > 0.97) {
                return centerColor;
            }

            float radiusScale = uBokehRadius * (uBokehStyle == 3 ? 16.0 : (uBokehStyle == 2 ? 13.0 : 10.5));
            vec2 stepSize = uTexelSize * radiusScale;

            vec3 accum = vec3(0.0);
            float weightSum = 0.0;

            // 16-tap Vogel spiral disc bokeh kernel for smooth circular optics
            const float GOLDEN_ANGLE = 2.39996323;
            for (int i = 0; i < 16; i++) {
                float fi = float(i) + 0.5;
                float r = sqrt(fi / 16.0);
                float theta = fi * GOLDEN_ANGLE;
                vec2 offset = vec2(cos(theta), sin(theta)) * r * stepSize;
                vec2 sampleUv = clamp(uv + offset, vec2(0.002), vec2(0.998));

                vec2 sMaskUv = clamp(maskUv + vec2(cos(theta), -sin(theta)) * r * uTexelSize * 8.0, vec2(0.0), vec2(1.0));
                float sMask = texture2D(uMaskTex, sMaskUv).r;

                // Prevent foreground subject colors from bleeding into blurred background
                float bgWeight = 1.0 - smoothstep(0.45, 0.85, sMask);
                vec3 sCol = texture2D(uCameraTex, sampleUv).rgb;

                // Subtle specular bokeh bloom for Circular & Soft Cinema presets
                float l = getLuma(sCol);
                float highlightBoost = (uBokehStyle == 2 || uBokehStyle == 1)
                    ? (1.0 + smoothstep(0.72, 1.0, l) * 1.15)
                    : 1.0;

                float w = (bgWeight + 0.08) * highlightBoost;
                accum += sCol * w;
                weightSum += w;
            }

            vec3 blurredBg = accum / max(weightSum, 0.001);
            return mix(blurredBg, centerColor, subjectAlpha);
        }

        vec3 applyColorGrading(vec3 baseColor) {
            vec3 c = baseColor;

            // Unsharp mask sharpness (skipped during Flat/LOG recording)
            if (uSharpness > 0.01 && uLogEnabled < 0.5) {
                vec3 n1 = texture2D(uCameraTex, vTexCoord + vec2(uTexelSize.x, 0.0)).rgb;
                vec3 n2 = texture2D(uCameraTex, vTexCoord - vec2(uTexelSize.x, 0.0)).rgb;
                vec3 n3 = texture2D(uCameraTex, vTexCoord + vec2(0.0, uTexelSize.y)).rgb;
                vec3 n4 = texture2D(uCameraTex, vTexCoord - vec2(0.0, uTexelSize.y)).rgb;
                vec3 blur = (n1 + n2 + n3 + n4) * 0.25;
                c = clamp(c + (c - blur) * (uSharpness * 1.25), 0.0, 1.0);
            }

            // Temperature & Tint
            c.r += uTemperature * 0.14;
            c.b -= uTemperature * 0.14;
            c.g -= uTint * 0.10;
            c.r += uTint * 0.05;
            c.b += uTint * 0.05;
            c = clamp(c, 0.0, 1.0);

            // Shadows & Highlights recovery
            float luma = getLuma(c);
            float invLuma = 1.0 - luma;
            float shadowMask = invLuma * invLuma;
            float highlightMask = luma * luma;
            c += uShadows * 0.28 * shadowMask;
            c += uHighlights * 0.26 * highlightMask;
            c = clamp(c, 0.0, 1.0);

            // Split-toning (shadow RGB + highlight RGB)
            float newLuma = getLuma(c);
            c += uShadowTint * (1.0 - smoothstep(0.0, 0.65, newLuma));
            c += uHighlightTint * smoothstep(0.35, 1.0, newLuma);
            c = clamp(c, 0.0, 1.0);

            // Filmic contrast around 0.5 pivot
            float contrastFactor = 1.0 + uContrast * 1.15;
            c = clamp((c - 0.5) * contrastFactor + 0.5, 0.0, 1.0);

            // Saturation / Monochrome
            float satLuma = getLuma(c);
            if (uMonochrome > 0.5) {
                // Red-filtered silver-halide monochrome weighting
                float bw = dot(c, vec3(0.30, 0.59, 0.11));
                c = vec3(bw);
            } else {
                float satFactor = clamp(1.0 + uSaturation, 0.0, 2.0);
                c = clamp(mix(vec3(satLuma), c, satFactor), 0.0, 1.0);
            }

            // Matte film fade (black point lift)
            if (uFade > 0.001) {
                c = c * (1.0 - uFade) + vec3(uFade);
            }

            return mix(baseColor, clamp(c, 0.0, 1.0), clamp(uIntensity, 0.0, 1.0));
        }

        void main() {
            vec3 color = texture2D(uCameraTex, vTexCoord).rgb;

            // 1. Real-time AI Cinematic Background Blur
            if (uBokehEnabled > 0.5 && uBokehRadius > 0.02) {
                color = sampleCinematicBokeh(vTexCoord, color);
            }

            // 2. LOG / Flat Profile vs Cinematic Color Grading
            if (uLogEnabled > 0.5) {
                vec3 flatColor = applyFlatLogStyle(color);
                if (uIsPreview > 0.5 && uLogMonitorLut > 0.5) {
                    color = applyRec709MonitorLut(flatColor);
                } else {
                    color = flatColor;
                }
            } else {
                color = applyColorGrading(color);
            }

            // 3. Preview-only pro monitoring HUD shaders (NEVER written to recorded video)
            if (uIsPreview > 0.5) {
                if (uPeakingEnabled > 0.5) {
                    float tl = getLuma(texture2D(uCameraTex, vTexCoord + vec2(-uTexelSize.x, -uTexelSize.y)).rgb);
                    float tc = getLuma(texture2D(uCameraTex, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb);
                    float tr = getLuma(texture2D(uCameraTex, vTexCoord + vec2(uTexelSize.x, -uTexelSize.y)).rgb);
                    float ml = getLuma(texture2D(uCameraTex, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb);
                    float mr = getLuma(texture2D(uCameraTex, vTexCoord + vec2(uTexelSize.x, 0.0)).rgb);
                    float bl = getLuma(texture2D(uCameraTex, vTexCoord + vec2(-uTexelSize.x, uTexelSize.y)).rgb);
                    float bc = getLuma(texture2D(uCameraTex, vTexCoord + vec2(0.0, uTexelSize.y)).rgb);
                    float br = getLuma(texture2D(uCameraTex, vTexCoord + vec2(uTexelSize.x, uTexelSize.y)).rgb);
                    float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
                    float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
                    float edge = sqrt(gx * gx + gy * gy);
                    if (edge > 0.42) {
                        color = mix(color, vec3(0.18, 0.55, 1.0), 0.82);
                    }
                }

                if (uZebraEnabled > 0.5) {
                    float l = getLuma(color);
                    if (l > 0.93) {
                        float stripe = sin((gl_FragCoord.x + gl_FragCoord.y) * 0.45 - uTimeSec * 6.0);
                        if (stripe > 0.25) {
                            color = mix(color, vec3(1.0, 0.24, 0.19), 0.72);
                        }
                    }
                }
            }

            gl_FragColor = vec4(color, 1.0);
        }
    """
}
