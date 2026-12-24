// 3x3 tent upsample

uniform sampler2D sourceTex;  // limited to the level being read

out vec4 color;

void main() {
  vec2 t = 1.0 / vec2(textureSize(sourceTex, 0));
  vec3 sum = vec3(0.0);
  for (int y = -1; y <= 1; ++y) {
    for (int x = -1; x <= 1; ++x) {
      sum += textureLod(sourceTex, uv + t * vec2(x, y), 0.0).rgb * float((2 - abs(x)) * (2 - abs(y)));
    }
  }
  color = vec4(sum / 16.0, 1.0);
}
