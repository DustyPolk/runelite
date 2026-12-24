package cinematicgraphics;

import lombok.Value;

/**
 * A finished 3d scene, before the interface is drawn over it.
 * <p>
 * The depth buffer must be reversed with an infinite far plane, so that view distance is {@link #DEPTH_SCALE} / depth.
 * Both the GPU plugin and 117 HD render this way.
 */
@Value
class SceneFrame
{
	static final float DEPTH_SCALE = 100f; // 2 * near plane

	int framebuffer;

	// Area of the framebuffer which holds the scene
	int x;
	int y;
	int width;
	int height;

	/**
	 * Projection scale: ndc.x = projectionX * view.x / view.z
	 */
	float projectionX;
	float projectionY;

	/**
	 * Camera angles in radians
	 */
	float pitch;
	float yaw;

	/**
	 * Whether the sun reaches this scene and its shadows aren't already drawn
	 */
	boolean sunShadows;
}
