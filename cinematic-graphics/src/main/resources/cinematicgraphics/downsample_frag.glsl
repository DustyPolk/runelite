// 13 tap downsample, Jimenez 2014

uniform sampler2D sourceTex;  // limited to the level being read
uniform bool first;

out vec4 color;

vec3 tap(vec2 texel, float x, float y) { return textureLod(sourceTex, uv + texel * vec2(x, y), 0.0).rgb; }

vec4 box(vec3 a, vec3 b, vec3 c, vec3 d) {
  vec3 mean = (a + b + c + d) * 0.25;
  // The first level is weighted against single bright pixels, which would flicker
  float w = first ? 1.0 / (1.0 + luminance(mean)) : 1.0;
  return vec4(mean, 1.0) * w;
}

void main() {
  vec2 t = 1.0 / vec2(textureSize(sourceTex, 0));
  vec3 a = tap(t, -2, 2), b = tap(t, 0, 2), c = tap(t, 2, 2);
  vec3 d = tap(t, -2, 0), e = tap(t, 0, 0), f = tap(t, 2, 0);
  vec3 g = tap(t, -2, -2), h = tap(t, 0, -2), i = tap(t, 2, -2);
  vec4 sum = box(tap(t, -1, 1), tap(t, 1, 1), tap(t, -1, -1), tap(t, 1, -1)) * 0.5;
  sum += (box(a, b, d, e) + box(b, c, e, f) + box(d, e, g, h) + box(e, f, h, i)) * 0.125;
  color = vec4(sum.rgb / sum.a, 1.0);
}
