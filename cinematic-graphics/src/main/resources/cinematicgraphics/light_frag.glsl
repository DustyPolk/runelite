// Ambient occlusion and one bounce of light, using the visibility bitmask method of
// Therrien, Levesque and Gilet, "Screen Space Indirect Lighting with Visibility
// Bitmask" (2023), and sun shadows by marching the depth buffer.
//
// View space is x right, y down, z forward, in game units. A tile is 128 units.

uniform sampler2D colorTex;
uniform sampler2D distanceTex;
uniform vec2 projection;
uniform vec3 sunDirection;  // towards the sun, in view space
uniform int slices;
uniform int steps;
uniform int shadowSteps;  // 0 when there is no sun

layout(location = 0) out vec4 lightOut;  // rgb = bounced light, a = visibility
layout(location = 1) out float shadowOut;

#define RADIUS 192.0
#define THICKNESS 150.0
#define SECTORS 32.0

#define SHADOW_LENGTH 700.0
#define SHADOW_THICKNESS 260.0

vec3 viewPosition(vec2 at, float dist) {
  vec2 ndc = at * 2.0 - 1.0;
  return vec3(ndc.x / projection.x, -ndc.y / projection.y, 1.0) * dist;
}

vec2 toScreen(vec3 p) { return vec2(p.x * projection.x, -p.y * projection.y) / p.z * 0.5 + 0.5; }

vec3 fetchPosition(ivec2 pixel, vec2 texel) {
  return viewPosition((vec2(pixel) + 0.5) * texel, texelFetch(distanceTex, pixel, 0).r);
}

// Uses the neighbour closer in depth on each axis, so normals stay correct at edges
vec3 viewNormal(ivec2 pixel, vec3 p, vec2 texel) {
  vec3 l = p - fetchPosition(pixel - ivec2(1, 0), texel);
  vec3 r = fetchPosition(pixel + ivec2(1, 0), texel) - p;
  vec3 b = p - fetchPosition(pixel - ivec2(0, 1), texel);
  vec3 t = fetchPosition(pixel + ivec2(0, 1), texel) - p;
  vec3 dx = abs(l.z) < abs(r.z) ? l : r;
  vec3 dy = abs(b.z) < abs(t.z) ? b : t;
  vec3 n = normalize(cross(dx, dy));
  return dot(n, p) > 0.0 ? -n : n;
}

uint sectorMask(float from, float to) {
  uint start = uint(from * SECTORS);
  uint count = uint(ceil((to - from) * SECTORS));
  if (count == 0u || start >= 32u) return 0u;
  uint bits = count >= 32u ? 0xffffffffu : (1u << count) - 1u;
  return bits << start;
}

vec4 gatherLight(vec3 p, vec3 n, vec2 texel) {
  vec3 toCamera = normalize(-p);
  float radius = RADIUS * 0.5 * projection.x / p.z;  // in uv.x
  if (radius < texel.x * 2.0) return vec4(0.0, 0.0, 0.0, 1.0);
  radius = min(radius, 0.25);
  float aspect = texel.y / texel.x;

  float jitter = noise(gl_FragCoord.xy);
  float jitter2 = noise(gl_FragCoord.xy + 37.0);
  vec3 bounced = vec3(0.0);
  float visibility = 0.0;

  for (int i = 0; i < slices; ++i) {
    float phi = (float(i) + jitter) * PI / float(slices);
    vec2 dir = vec2(cos(phi), sin(phi));
    vec3 viewDir = vec3(dir.x, -dir.y, 0.0);
    vec3 ortho = viewDir - toCamera * dot(viewDir, toCamera);
    vec3 axis = normalize(cross(ortho, toCamera));
    vec3 projected = n - axis * dot(n, axis);
    float projectedLength = length(projected);
    float cosN = clamp(dot(projected, toCamera) / max(projectedLength, 1e-4), -1.0, 1.0);
    float normalAngle = sign(dot(ortho, projected)) * acos(cosN);

    uint occluded = 0u;
    for (float side = -1.0; side <= 1.0; side += 2.0) {
      for (int s = 0; s < steps; ++s) {
        float t = (float(s) + jitter2) / float(steps);
        t = t * t * radius + texel.x * 1.5;
        vec2 at = uv + side * t * vec2(dir.x, dir.y * aspect);
        if (any(lessThan(at, vec2(0.0))) || any(greaterThan(at, vec2(1.0)))) break;

        float lod = clamp(log2(t / texel.x) - 3.0, 0.0, 4.0);
        vec3 delta = viewPosition(at, textureLod(distanceTex, at, lod).r) - p;
        float len = length(delta);
        if (len > RADIUS * 2.0) continue;

        vec2 angles = acos(clamp(vec2(dot(delta / len, toCamera),
                                      dot(normalize(delta - toCamera * THICKNESS), toCamera)), -1.0, 1.0));
        angles = clamp((side * angles - normalAngle + HALF_PI) / PI, 0.0, 1.0);
        uint mask = sectorMask(min(angles.x, angles.y), max(angles.x, angles.y));
        uint fresh = mask & ~occluded;
        occluded |= mask;
        if (fresh != 0u) {
          float facing = max(dot(n, delta / len), 0.0);
          bounced += toLinear(textureLod(colorTex, at, lod).rgb) * facing * float(bitCount(fresh)) / SECTORS;
        }
      }
    }
    visibility += 1.0 - float(bitCount(occluded)) / SECTORS;
  }
  return vec4(bounced, visibility) / float(slices);
}

float sunVisibility(vec3 p, vec3 n) {
  // Surfaces turned away from the sun are already shaded by the game
  float facing = dot(n, sunDirection);
  if (facing <= 0.0) return 1.0;

  float jitter = noise(gl_FragCoord.xy + 71.0);
  float shade = 0.0;
  for (int i = 0; i < shadowSteps; ++i) {
    float t = (float(i) + jitter) / float(shadowSteps);
    t *= mix(0.4, 1.0, t);
    vec3 q = p + sunDirection * t * SHADOW_LENGTH;
    if (q.z < 60.0) break;
    vec2 at = toScreen(q);
    if (any(lessThan(at, vec2(0.0))) || any(greaterThan(at, vec2(1.0)))) break;
    float behind = q.z - textureLod(distanceTex, at, 0.0).r;
    if (behind > 2.0 + p.z * 0.002 && behind < SHADOW_THICKNESS) {
      // Fade out towards the end of the ray instead of cutting tall shadows off
      shade = 1.0 - smoothstep(0.6, 1.0, t);
      break;
    }
  }
  return 1.0 - shade * smoothstep(0.0, 0.2, facing);
}

void main() {
  ivec2 pixel = ivec2(gl_FragCoord.xy);
  vec2 texel = 1.0 / vec2(textureSize(distanceTex, 0));
  float dist = texelFetch(distanceTex, pixel, 0).r;
  lightOut = vec4(0.0, 0.0, 0.0, 1.0);
  shadowOut = 1.0;
  if (dist >= SKY_DISTANCE * 0.99) return;

  vec3 p = viewPosition(uv, dist);
  vec3 n = viewNormal(pixel, p, texel);
  p += n * (0.5 + dist * 0.001);  // keep surfaces from shading themselves

  lightOut = gatherLight(p, n, texel);
  if (shadowSteps > 0) shadowOut = sunVisibility(p, n);
}
