// One axis of an edge-preserving blur

uniform sampler2D distanceTex;
uniform sampler2D lightTex;
uniform sampler2D shadowTex;
uniform bool horizontal;

layout(location = 0) out vec4 lightOut;
layout(location = 1) out float shadowOut;

#define LIGHT_RADIUS 5
#define SHADOW_RADIUS 3

void main() {
  ivec2 axis = horizontal ? ivec2(1, 0) : ivec2(0, 1);
  ivec2 pixel = ivec2(gl_FragCoord.xy);
  ivec2 last = textureSize(distanceTex, 0) - 1;
  float dist = texelFetch(distanceTex, pixel, 0).r;
  // Slope of the surface along the axis, so that a floor seen at an angle still blurs
  float back = dist - texelFetch(distanceTex, max(pixel - axis, ivec2(0)), 0).r;
  float ahead = texelFetch(distanceTex, min(pixel + axis, last), 0).r - dist;
  float slope = abs(back) < abs(ahead) ? back : ahead;

  vec4 light = vec4(0.0);
  float shadow = 0.0;
  float lightWeight = 0.0, shadowWeight = 0.0;
  for (int i = -LIGHT_RADIUS; i <= LIGHT_RADIUS; ++i) {
    ivec2 at = clamp(pixel + axis * i, ivec2(0), last);
    float error = abs(texelFetch(distanceTex, at, 0).r - (dist + slope * float(i)));
    float w = exp(-error / (1.0 + dist * 0.004));
    light += texelFetch(lightTex, at, 0) * w;
    lightWeight += w;
    if (abs(i) <= SHADOW_RADIUS) {
      shadow += texelFetch(shadowTex, at, 0).r * w;
      shadowWeight += w;
    }
  }
  lightOut = light / lightWeight;
  shadowOut = shadow / shadowWeight;
}
