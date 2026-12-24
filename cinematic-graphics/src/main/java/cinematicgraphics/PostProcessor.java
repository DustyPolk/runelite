package cinematicgraphics;

import static org.lwjgl.opengl.GL45C.*;

/**
 * Draws the effects over a finished scene. Must be created, used and freed with the renderer's OpenGL context current.
 */
class PostProcessor
{
	private static final int BLOOM_LEVELS = 6;
	private static final float SUN_X = -50, SUN_Y = -55, SUN_Z = -50; // same heading as the game's own model lighting
	private static final int TIMER_FRAMES = 4;
	private static final int MIN_SIZE = 1 << BLOOM_LEVELS; // so that every texture level exists

	private final Program depthProgram = new Program("depth_frag.glsl");
	private final Program lightProgram = new Program("light_frag.glsl");
	private final Program denoiseProgram = new Program("denoise_frag.glsl");
	private final Program relightProgram = new Program("relight_frag.glsl");
	private final Program downsampleProgram = new Program("downsample_frag.glsl");
	private final Program upsampleProgram = new Program("upsample_frag.glsl");
	private final Program finishProgram = new Program("finish_frag.glsl");

	private final int vertexArray = glCreateVertexArrays();
	private final int framebuffer = glCreateFramebuffers();
	private final int copyFramebuffer = glCreateFramebuffers();

	// Scene resolution
	private int width, height;
	private int color, depth, hdr;
	private int bloom; // half resolution

	// Lighting resolution
	private int divisor;
	private int lightWidth, lightHeight;
	private int distance;
	private final int[] light = new int[2];
	private final int[] shadow = new int[2];

	private final int[] timers = new int[TIMER_FRAMES * 2];
	private int frame;
	private float gpuMillis;

	PostProcessor()
	{
		glCreateQueries(GL_TIMESTAMP, timers);
	}

	/**
	 * GPU time of a recent frame, or 0 if not known yet
	 */
	float getGpuMillis()
	{
		return gpuMillis;
	}

	void process(SceneFrame scene, CinematicGraphicsConfig config)
	{
		if (scene.getWidth() < MIN_SIZE || scene.getHeight() < MIN_SIZE)
		{
			return;
		}

		try (GlState ignored = new GlState())
		{
			final int timer = frame++ % TIMER_FRAMES * 2;
			readTimer(timer);
			glQueryCounter(timers[timer], GL_TIMESTAMP);

			final Quality quality = config.quality();
			resize(scene.getWidth(), scene.getHeight(), quality.getDivisor());
			glBindVertexArray(vertexArray);

			copyScene(scene);

			final boolean sun = scene.isSunShadows() && config.sunShadows() > 0;
			final boolean lighting = sun || config.ambientOcclusion() > 0 || config.bouncedLight() > 0;
			if (lighting)
			{
				drawLight(scene, quality, sun);
			}
			else
			{
				clearLight();
			}

			glBindTextureUnit(0, color);
			glBindTextureUnit(1, depth);
			glBindTextureUnit(2, distance);
			glBindTextureUnit(3, light[0]);
			glBindTextureUnit(4, shadow[0]);
			target(width, height, hdr, 0, 0);
			relightProgram
				.set("colorTex", 0)
				.set("depthTex", 1)
				.set("distanceTex", 2)
				.set("lightTex", 3)
				.set("shadowTex", 4)
				.set("depthScale", SceneFrame.DEPTH_SCALE)
				.set("occlusion", config.ambientOcclusion() / 100f)
				.set("bounce", config.bouncedLight() / 100f)
				.set("shadow", sun ? config.sunShadows() / 100f : 0f)
				.draw();

			if (config.bloom() > 0 || config.haze() > 0)
			{
				drawBloom();
			}

			finish(scene, config);
			glQueryCounter(timers[timer + 1], GL_TIMESTAMP);
		}
	}

	/**
	 * Copies the scene out of the renderer's framebuffer, which also resolves anti-aliasing
	 */
	private void copyScene(SceneFrame scene)
	{
		glNamedFramebufferTexture(copyFramebuffer, GL_COLOR_ATTACHMENT0, color, 0);
		glNamedFramebufferTexture(copyFramebuffer, GL_DEPTH_ATTACHMENT, depth, 0);
		glBlitNamedFramebuffer(scene.getFramebuffer(), copyFramebuffer,
			scene.getX(), scene.getY(), scene.getX() + width, scene.getY() + height,
			0, 0, width, height,
			GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT, GL_NEAREST);
	}

	private void drawLight(SceneFrame scene, Quality quality, boolean sun)
	{
		glBindTextureUnit(0, depth);
		target(lightWidth, lightHeight, distance, 0, 0);
		depthProgram
			.set("depthTex", 0)
			.set("depthScale", SceneFrame.DEPTH_SCALE)
			.set("divisor", divisor)
			.draw();
		glGenerateTextureMipmap(distance);
		glGenerateTextureMipmap(color);

		final float[] sunDirection = sunDirection(scene.getPitch(), scene.getYaw());
		glBindTextureUnit(0, color);
		glBindTextureUnit(1, distance);
		target(lightWidth, lightHeight, light[0], shadow[0], 0);
		lightProgram
			.set("colorTex", 0)
			.set("distanceTex", 1)
			.set("projection", scene.getProjectionX(), scene.getProjectionY())
			.set("sunDirection", sunDirection[0], sunDirection[1], sunDirection[2])
			.set("slices", quality.getSlices())
			.set("steps", quality.getSteps())
			.set("shadowSteps", sun ? quality.getShadowSteps() : 0)
			.draw();

		denoiseProgram
			.set("distanceTex", 1)
			.set("lightTex", 2)
			.set("shadowTex", 3);
		for (int pass = 0; pass < 2; ++pass)
		{
			glBindTextureUnit(2, light[pass]);
			glBindTextureUnit(3, shadow[pass]);
			target(lightWidth, lightHeight, light[1 - pass], shadow[1 - pass], 0);
			denoiseProgram
				.set("horizontal", 1 - pass)
				.draw();
		}
	}

	private void clearLight()
	{
		target(lightWidth, lightHeight, light[0], shadow[0], 0);
		glClearNamedFramebufferfv(framebuffer, GL_COLOR, 0, new float[]{0, 0, 0, 1});
		glClearNamedFramebufferfv(framebuffer, GL_COLOR, 1, new float[]{1, 1, 1, 1});
	}

	private void drawBloom()
	{
		downsampleProgram.set("sourceTex", 0);
		for (int level = 0; level < BLOOM_LEVELS; ++level)
		{
			glBindTextureUnit(0, level == 0 ? hdr : bloom);
			limitBloomLevels(Math.max(level - 1, 0));
			target(bloomSize(width, level), bloomSize(height, level), bloom, 0, level);
			downsampleProgram
				.set("first", level == 0 ? 1 : 0)
				.draw();
		}

		// Work back up, mixing each blurrier level into the sharper one
		glBindTextureUnit(0, bloom);
		glEnable(GL_BLEND);
		glBlendColor(0, 0, 0, .6f);
		glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA);
		upsampleProgram.set("sourceTex", 0);
		for (int level = BLOOM_LEVELS - 2; level >= 0; --level)
		{
			limitBloomLevels(level + 1);
			target(bloomSize(width, level), bloomSize(height, level), bloom, 0, level);
			upsampleProgram.draw();
		}
		glDisable(GL_BLEND);
		glTextureParameteri(bloom, GL_TEXTURE_BASE_LEVEL, 0);
		glTextureParameteri(bloom, GL_TEXTURE_MAX_LEVEL, BLOOM_LEVELS - 1);
	}

	/**
	 * A texture can't be sampled while one of its levels is drawn to, unless that level is excluded
	 */
	private void limitBloomLevels(int level)
	{
		glTextureParameteri(bloom, GL_TEXTURE_BASE_LEVEL, level);
		glTextureParameteri(bloom, GL_TEXTURE_MAX_LEVEL, level);
	}

	private void finish(SceneFrame scene, CinematicGraphicsConfig config)
	{
		glBindTextureUnit(0, hdr);
		glBindTextureUnit(1, bloom);
		glBindTextureUnit(2, depth);
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, scene.getFramebuffer());
		glViewport(scene.getX(), scene.getY(), width, height);
		final Look look = config.look();
		finishProgram
			.set("hdrTex", 0)
			.set("bloomTex", 1)
			.set("depthTex", 2)
			.set("origin", scene.getX(), scene.getY())
			.set("depthScale", SceneFrame.DEPTH_SCALE)
			.set("bloom", config.bloom() / 100f)
			.set("haze", config.haze() / 100f)
			.set("sharpening", config.sharpening() / 100f)
			.set("exposure", look.getExposure())
			.set("contrast", look.getContrast())
			.set("vibrance", look.getVibrance())
			.set("splitTone", look.getSplitTone())
			.set("vignette", look.getVignette())
			.draw();
	}

	/**
	 * Direction towards the sun in view space
	 */
	static float[] sunDirection(float pitch, float yaw)
	{
		final float length = (float) Math.sqrt(SUN_X * SUN_X + SUN_Y * SUN_Y + SUN_Z * SUN_Z);
		final float x = SUN_X / length, y = SUN_Y / length, z = SUN_Z / length;
		final float yawSin = (float) Math.sin(yaw), yawCos = (float) Math.cos(yaw);
		final float pitchSin = (float) Math.sin(pitch), pitchCos = (float) Math.cos(pitch);
		final float forward = z * yawCos - x * yawSin;
		return new float[]{
			x * yawCos + z * yawSin,
			y * pitchCos - forward * pitchSin,
			y * pitchSin + forward * pitchCos
		};
	}

	private void target(int targetWidth, int targetHeight, int texture0, int texture1, int level)
	{
		glNamedFramebufferTexture(framebuffer, GL_COLOR_ATTACHMENT0, texture0, level);
		glNamedFramebufferTexture(framebuffer, GL_COLOR_ATTACHMENT1, texture1, 0);
		glNamedFramebufferDrawBuffers(framebuffer, texture1 == 0
			? new int[]{GL_COLOR_ATTACHMENT0}
			: new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
		glViewport(0, 0, targetWidth, targetHeight);
	}

	private void readTimer(int timer)
	{
		if (frame > TIMER_FRAMES && glGetQueryObjecti(timers[timer + 1], GL_QUERY_RESULT_AVAILABLE) == GL_TRUE)
		{
			gpuMillis = (glGetQueryObjecti64(timers[timer + 1], GL_QUERY_RESULT)
				- glGetQueryObjecti64(timers[timer], GL_QUERY_RESULT)) / 1e6f;
		}
	}

	private static int bloomSize(int size, int level)
	{
		return Math.max(1, size >> level + 1);
	}

	private void resize(int newWidth, int newHeight, int newDivisor)
	{
		if (newWidth == width && newHeight == height && newDivisor == divisor)
		{
			return;
		}

		freeTextures();
		width = newWidth;
		height = newHeight;
		divisor = newDivisor;
		lightWidth = Math.max(1, width / divisor);
		lightHeight = Math.max(1, height / divisor);

		color = createTexture(GL_RGBA8, width, height, 6, GL_LINEAR_MIPMAP_LINEAR);
		depth = createTexture(GL_DEPTH_COMPONENT32F, width, height, 1, GL_NEAREST);
		hdr = createTexture(GL_RGBA16F, width, height, 1, GL_LINEAR);
		bloom = createTexture(GL_RGBA16F, bloomSize(width, 0), bloomSize(height, 0), BLOOM_LEVELS, GL_LINEAR_MIPMAP_NEAREST);
		distance = createTexture(GL_R32F, lightWidth, lightHeight, 5, GL_NEAREST_MIPMAP_NEAREST);
		for (int i = 0; i < 2; ++i)
		{
			light[i] = createTexture(GL_RGBA16F, lightWidth, lightHeight, 1, GL_NEAREST);
			shadow[i] = createTexture(GL_R8, lightWidth, lightHeight, 1, GL_NEAREST);
		}
	}

	private static int createTexture(int format, int width, int height, int levels, int filter)
	{
		final int texture = glCreateTextures(GL_TEXTURE_2D);
		glTextureStorage2D(texture, levels, format, width, height);
		glTextureParameteri(texture, GL_TEXTURE_MIN_FILTER, filter);
		glTextureParameteri(texture, GL_TEXTURE_MAG_FILTER,
			filter == GL_NEAREST || filter == GL_NEAREST_MIPMAP_NEAREST ? GL_NEAREST : GL_LINEAR);
		glTextureParameteri(texture, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		glTextureParameteri(texture, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		return texture;
	}

	private void freeTextures()
	{
		glDeleteTextures(new int[]{color, depth, hdr, bloom, distance, light[0], light[1], shadow[0], shadow[1]});
	}

	void free()
	{
		freeTextures();
		glDeleteFramebuffers(framebuffer);
		glDeleteFramebuffers(copyFramebuffer);
		glDeleteVertexArrays(vertexArray);
		glDeleteQueries(timers);
		depthProgram.free();
		lightProgram.free();
		denoiseProgram.free();
		relightProgram.free();
		downsampleProgram.free();
		upsampleProgram.free();
		finishProgram.free();
	}
}
