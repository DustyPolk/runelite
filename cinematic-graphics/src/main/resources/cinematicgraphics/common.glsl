#define PI 3.14159265
#define HALF_PI 1.57079633
#define SKY_DISTANCE 1e6

// Brightest value that a white pixel is expanded to, which is what makes it glow
#define HDR_RANGE 0.85

in vec2 uv;

uniform float depthScale;

// Depth is 0 for sky, and nearly 0 for the filler that 117 HD draws under gaps in the ground
float viewDistance(float depth) { return depthScale / max(depth, depthScale / SKY_DISTANCE); }

float max3(vec3 v) { return max(v.r, max(v.g, v.b)); }

float luminance(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

vec3 toLinear(vec3 c) { return pow(c, vec3(2.2)); }

vec3 toGamma(vec3 c) { return pow(c, vec3(1.0 / 2.2)); }

// The scene arrives as finished 8 bit colors. These two are exact inverses, so a
// pixel that no effect touches comes out unchanged.
vec3 expand(vec3 c) { return c / (1.0 - HDR_RANGE * max3(c)); }

vec3 compress(vec3 c) { return c / (1.0 + HDR_RANGE * max3(c)); }

// Interleaved gradient noise, Jimenez 2014
float noise(vec2 pixel) { return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))); }
