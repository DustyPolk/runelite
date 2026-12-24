// Converts the depth buffer to view distance

uniform sampler2D depthTex;
uniform int divisor;

out float distance_;

void main() {
  distance_ = viewDistance(texelFetch(depthTex, ivec2(gl_FragCoord.xy) * divisor, 0).r);
}
