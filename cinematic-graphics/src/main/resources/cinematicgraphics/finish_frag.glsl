// Bloom, haze, sharpening and grading

uniform sampler2D hdrTex;
uniform sampler2D bloomTex;
uniform sampler2D depthTex;
uniform vec2 origin;  // of the scene within the framebuffer
uniform float bloom;
uniform float haze;
uniform float sharpening;
uniform float exposure;
uniform float contrast;
uniform float vibrance;
uniform float splitTone;
uniform float vignette;

out vec4 fragColor;

vec3 fetchGamma(ivec2 p) {
  return toGamma(compress(texelFetch(hdrTex, clamp(p, ivec2(0), textureSize(hdrTex, 0) - 1), 0).rgb));
}

void main() {
  ivec2 pixel = ivec2(gl_FragCoord.xy - origin);
  vec4 source = texelFetch(hdrTex, pixel, 0);
  vec3 color = source.rgb;

  if (sharpening > 0.0) {
    vec3 c = toGamma(compress(color));
    vec3 n = fetchGamma(pixel + ivec2(0, 1)), s = fetchGamma(pixel - ivec2(0, 1));
    vec3 e = fetchGamma(pixel + ivec2(1, 0)), w = fetchGamma(pixel - ivec2(1, 0));
    vec3 lo = min(c, min(min(n, s), min(e, w)));
    vec3 hi = max(c, max(max(n, s), max(e, w)));
    vec3 sharp = c + (c - (n + s + e + w) * 0.25) * sharpening;
    // Staying within the neighbours' range avoids halos
    color = expand(toLinear(clamp(sharp, lo, hi)));
  }

  float dist = viewDistance(texelFetch(depthTex, pixel, 0).r);
  if (haze > 0.0 && dist < SKY_DISTANCE * 0.99) {
    // Fading into a heavily blurred scene looks like light scattering in air, and
    // follows whatever sky and fog colors the renderer uses
    float amount = 1.0 - exp(-pow(max(dist - 1200.0, 0.0) / 6000.0, 1.5) * haze * 4.0);
    vec3 air = textureLod(bloomTex, uv, 4.0).rgb * vec3(0.95, 1.0, 1.1);
    color = mix(color, air, amount * 0.7);
  }
  if (bloom > 0.0) color = mix(color, textureLod(bloomTex, uv, 0.0).rgb, bloom * 0.2);

  color = toGamma(compress(color * exposure));

  color = mix(color, color * color * (3.0 - 2.0 * color), contrast);
  float luma = luminance(color);
  float saturation = max3(color) - min(color.r, min(color.g, color.b));
  color = mix(vec3(luma), color, 1.0 + vibrance * (1.0 - saturation));
  vec3 tint = mix(vec3(0.90, 0.99, 1.14), vec3(1.08, 1.01, 0.90), smoothstep(0.1, 0.75, luma));
  color *= mix(vec3(1.0), tint, splitTone);
  vec2 v = uv - 0.5;
  color *= 1.0 - vignette * smoothstep(0.15, 0.75, dot(v, v) * 1.5);

  // Dither to hide banding in the 8 bit target. Less than half a step, so flat colors
  // are kept exactly.
  color += (noise(gl_FragCoord.xy) - 0.5) * 0.9 / 255.0;
  fragColor = vec4(clamp(color, 0.0, 1.0), source.a);
}
