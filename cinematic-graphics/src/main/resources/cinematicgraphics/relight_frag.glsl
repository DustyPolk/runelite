// Applies the lighting to the scene and expands it to HDR

uniform sampler2D colorTex;
uniform sampler2D depthTex;
uniform sampler2D distanceTex;
uniform sampler2D lightTex;
uniform sampler2D shadowTex;
uniform float occlusion;
uniform float bounce;
uniform float shadow;

out vec4 hdr;

void main() {
  vec4 source = texelFetch(colorTex, ivec2(gl_FragCoord.xy), 0);
  vec3 color = toLinear(source.rgb);
  float dist = viewDistance(texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r);

  if (dist < SKY_DISTANCE * 0.99) {
    // Upsample from lighting resolution, ignoring samples from other surfaces
    ivec2 size = textureSize(lightTex, 0);
    vec2 at = uv * vec2(size) - 0.5;
    ivec2 base = ivec2(floor(at));
    vec2 f = at - vec2(base);
    vec4 light = vec4(0.0);
    float sun = 0.0;
    float total = 0.0;
    for (int i = 0; i < 4; ++i) {
      ivec2 o = ivec2(i & 1, i >> 1);
      ivec2 p = clamp(base + o, ivec2(0), size - 1);
      vec2 b = mix(1.0 - f, f, vec2(o));
      float w = (b.x * b.y + 1e-3) / (1.0 + abs(texelFetch(distanceTex, p, 0).r - dist));
      light += texelFetch(lightTex, p, 0) * w;
      sun += texelFetch(shadowTex, p, 0).r * w;
      total += w;
    }
    light /= total;
    light.a *= sqrt(light.a);  // the game's flat lighting hides realistic amounts
    sun /= total;

    // Bright surfaces also light their own creases, Jimenez 2016
    vec3 a = 2.0404 * color - 0.3324;
    vec3 b = -4.7951 * color + 0.6417;
    vec3 c = 2.7552 * color + 0.6903;
    vec3 ao = max(vec3(light.a), ((light.a * a + b) * light.a + c) * light.a);

    // Only the lit result is known, so the surface color is estimated from it
    vec3 albedo = color / max(max3(color), 0.12) * 0.6;
    vec3 lit = color * mix(vec3(1.0), ao, occlusion);
    lit *= mix(vec3(1.0), mix(vec3(0.30, 0.36, 0.50), vec3(1.0), sun), shadow);
    color = lit + light.rgb * albedo * bounce;
  }
  hdr = vec4(expand(min(color, vec3(1.0))), source.a);
}
