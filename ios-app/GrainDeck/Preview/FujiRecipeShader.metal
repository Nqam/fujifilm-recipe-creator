#include <metal_stdlib>
using namespace metal;

struct VertexIn {
    float2 position [[attribute(0)]];
    float2 texCoord [[attribute(1)]];
};

struct VertexOut {
    float4 position [[position]];
    float2 texCoord;
};

struct FujiUniforms {
    int bypass;
    int splitMode;
    float splitPos;
    int isMono;
    float saturation;
    float contrast;
    float highlight;
    float shadow;
    float clarity;
    float sharpness;
    float highIsoNR;
    float drCompression;
    float colorChrome;
    float colorChromeBlue;
    float grainAmount;
    float grainScale;
    float2 scale;
    float2 monoShift;
    float4 wbGain;
    float4 monoWeights;
};

vertex VertexOut fujiVertex(VertexIn in [[stage_in]], constant FujiUniforms &u [[buffer(1)]]) {
    VertexOut out;
    out.position = float4(in.position * u.scale, 0.0, 1.0);
    out.texCoord = in.texCoord;
    return out;
}

static float rand2D(float2 co) {
    return fract(sin(dot(co, float2(12.9898, 78.233))) * 43758.5453);
}

static float3 applyToneCurve(float3 c, float contrast, float hi, float sh, float clarity, float drCompression) {
    float3 res = float3(0.5) + (c - float3(0.5)) * contrast;
    float3 hiMask = clamp((res - 0.45) / 0.55, 0.0, 1.0);
    float3 shMask = clamp((0.55 - res) / 0.55, 0.0, 1.0);
    if (drCompression > 0.001) {
        res -= drCompression * 0.14 * pow(hiMask, float3(1.4));
        res += drCompression * 0.04 * shMask;
    }
    res += hi * 0.045 * hiMask;
    res -= sh * 0.045 * shMask;
    float3 midMask = 1.0 - abs(res - 0.5) * 2.0;
    res += (res - 0.5) * clarity * 0.04 * midMask;
    return clamp(res, 0.0, 1.0);
}

fragment float4 fujiFragment(
    VertexOut in [[stage_in]],
    texture2d<float> tex [[texture(0)]],
    sampler samp [[sampler(0)]],
    constant FujiUniforms &u [[buffer(0)]]
) {
    float4 src = tex.sample(samp, in.texCoord);
    if (u.bypass == 1 || (u.splitMode == 1 && in.texCoord.x < u.splitPos)) {
        return src;
    }

    float3 baseRgb = src.rgb;
    if (abs(u.sharpness) > 0.01 || abs(u.highIsoNR) > 0.01) {
        float2 texel = 1.0 / float2(max(tex.get_width(), 1u), max(tex.get_height(), 1u));
        float3 n1 = tex.sample(samp, in.texCoord + float2(texel.x, 0.0)).rgb;
        float3 n2 = tex.sample(samp, in.texCoord - float2(texel.x, 0.0)).rgb;
        float3 n3 = tex.sample(samp, in.texCoord + float2(0.0, texel.y)).rgb;
        float3 n4 = tex.sample(samp, in.texCoord - float2(0.0, texel.y)).rgb;
        float3 avg = (n1 + n2 + n3 + n4) * 0.25;
        float3 detail = baseRgb - avg;
        if (u.highIsoNR > 0.0) {
            baseRgb = mix(baseRgb, avg, clamp(u.highIsoNR * 0.14, 0.0, 0.55));
        } else if (u.highIsoNR < 0.0) {
            baseRgb += detail * (-u.highIsoNR * 0.06);
        }
        baseRgb += detail * (u.sharpness * 0.18);
        baseRgb = clamp(baseRgb, 0.0, 1.0);
    }

    float3 col = baseRgb * u.wbGain.xyz;

    if (u.isMono == 1) {
        float m = clamp(dot(col, u.monoWeights.xyz), 0.0, 1.0);
        float3 mono = applyToneCurve(float3(m), u.contrast, u.highlight, u.shadow, u.clarity, u.drCompression);
        float toneWeight = clamp(sin(mono.r * 3.14159) * 1.15, 0.0, 1.0);
        col = float3(
            mono.r + (u.monoShift.x + u.monoShift.y * 0.6) * toneWeight,
            mono.g - u.monoShift.y * toneWeight,
            mono.b + (-u.monoShift.x + u.monoShift.y * 0.6) * toneWeight
        );
    } else {
        float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
        float3 chroma = col - float3(luma);
        col = float3(luma) + chroma * u.saturation;

        float satMeasure = length(chroma);
        col *= (1.0 - u.colorChrome * satMeasure * 0.45);

        float blueDominance = clamp(col.b - max(col.r, col.g), 0.0, 1.0);
        col *= (1.0 - u.colorChromeBlue * blueDominance * 0.55);

        col = applyToneCurve(col, u.contrast, u.highlight, u.shadow, u.clarity, u.drCompression);
    }

    if (u.grainAmount > 0.001) {
        float n = rand2D(floor(in.texCoord * u.grainScale)) - 0.5;
        col += float3(n * u.grainAmount);
    }

    return float4(clamp(col, 0.0, 1.0), 1.0);
}
