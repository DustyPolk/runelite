package cinematicgraphics;

import java.nio.ByteBuffer;
import org.junit.After;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import static org.lwjgl.opengl.GL45C.*;
import org.lwjgl.system.MemoryUtil;

public class PostProcessorTest
{
	private static final int WIDTH = 320, HEIGHT = 200;
	// The scene doesn't fill the framebuffer, like in fixed mode
	private static final int X = 16, Y = 40, SCENE_WIDTH = 256, SCENE_HEIGHT = 128;

	private static final int GREY = 0x80, RED = 0xC0;

	private GlContext context;
	private PostProcessor postProcessor;
	private int framebuffer;

	@Before
	public void before()
	{
		context = new GlContext();
		glClipControl(GL_LOWER_LEFT, GL_ZERO_TO_ONE);
		postProcessor = new PostProcessor();
		framebuffer = createScene();
	}

	@After
	public void after()
	{
		if (postProcessor != null)
		{
			postProcessor.free();
			assertEquals(GL_NO_ERROR, glGetError());
			context.close();
		}
	}

	@Test
	public void sceneIsUnchangedWithEverythingOff()
	{
		final byte[] before = read();
		postProcessor.process(frame(true), new TestConfig());
		assertArrayEquals(before, read());
	}

	@Test
	public void onlyTheSceneAreaIsDrawnTo()
	{
		final byte[] before = read();
		final TestConfig config = new TestConfig();
		config.look = Look.CINEMATIC;
		config.occlusion = config.bounce = config.shadows = config.bloom = config.haze = config.sharpening = 100;
		postProcessor.process(frame(true), config);
		final byte[] after = read();

		int changed = 0;
		for (int i = 0; i < before.length; ++i)
		{
			final int x = i / 4 % WIDTH, y = i / 4 / WIDTH;
			if (x < X || y < Y || x >= X + SCENE_WIDTH || y >= Y + SCENE_HEIGHT)
			{
				assertEquals("pixel outside of the scene at " + x + "," + y, before[i], after[i]);
			}
			else if (before[i] != after[i])
			{
				++changed;
			}
		}
		assertTrue(changed > 0);
	}

	@Test
	public void occlusionDarkensGroundNextToWall()
	{
		final TestConfig config = new TestConfig();
		config.occlusion = 100;
		postProcessor.process(frame(true), config);
		final byte[] after = read();
		assertTrue("next to the wall: " + red(after, 122, 64), red(after, 122, 64) < GREY - 15);
		assertEquals("open ground", GREY, red(after, 30, 64), 2);
	}

	@Test
	public void wallColorBouncesOntoGround()
	{
		final TestConfig config = new TestConfig();
		config.bounce = 100;
		postProcessor.process(frame(true), config);
		final byte[] after = read();
		final int i = index(122, 64);
		assertTrue("red should exceed green", (after[i] & 0xff) > (after[i + 1] & 0xff) + 3);
	}

	@Test
	public void sunShadowsOnlyWhenTheSceneNeedsThem()
	{
		final TestConfig config = new TestConfig();
		config.shadows = 100;
		final byte[] before = read();
		postProcessor.process(frame(false), config);
		assertArrayEquals(before, read());

		// Looking straight down with north up, the sun is to the lower left of the screen
		postProcessor.process(frame(true), config);
		final byte[] after = read();
		assertTrue("shadow side: " + red(after, 170, 64), red(after, 170, 64) < GREY - 20);
		assertEquals("sunny side", GREY, red(after, 110, 64), 2);
	}

	@Test
	public void rendererStateIsRestored()
	{
		final int texture = glGenTextures(), sampler = glGenSamplers(), vertexArray = glGenVertexArrays();
		glActiveTexture(GL_TEXTURE2);
		glBindTexture(GL_TEXTURE_2D, texture);
		glBindSampler(2, sampler);
		glActiveTexture(GL_TEXTURE1);
		final int array = glGenTextures();
		glBindTexture(GL_TEXTURE_2D_ARRAY, array);
		glBindVertexArray(vertexArray);
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
		glViewport(1, 2, 3, 4);
		glEnable(GL_BLEND);
		glEnable(GL_CULL_FACE);
		glBlendFuncSeparate(GL_ONE, GL_ZERO, GL_DST_ALPHA, GL_ONE);

		final TestConfig config = new TestConfig();
		config.occlusion = config.bloom = 100;
		postProcessor.process(frame(true), config);

		assertEquals(GL_TEXTURE1, glGetInteger(GL_ACTIVE_TEXTURE));
		assertEquals(array, glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY));
		assertEquals(vertexArray, glGetInteger(GL_VERTEX_ARRAY_BINDING));
		assertEquals(framebuffer, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
		assertEquals(0, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
		assertEquals(0, glGetInteger(GL_CURRENT_PROGRAM));
		assertTrue(glIsEnabled(GL_BLEND));
		assertTrue(glIsEnabled(GL_CULL_FACE));
		assertEquals(GL_ZERO, glGetInteger(GL_BLEND_DST_RGB));
		assertEquals(GL_DST_ALPHA, glGetInteger(GL_BLEND_SRC_ALPHA));
		final int[] viewport = new int[4];
		glGetIntegerv(GL_VIEWPORT, viewport);
		assertArrayEquals(new int[]{1, 2, 3, 4}, viewport);
		glActiveTexture(GL_TEXTURE2);
		assertEquals(texture, glGetInteger(GL_TEXTURE_BINDING_2D));
		assertEquals(sampler, glGetInteger(GL_SAMPLER_BINDING));
	}

	private SceneFrame frame(boolean sunShadows)
	{
		// Looking straight down
		return new SceneFrame(framebuffer, X, Y, SCENE_WIDTH, SCENE_HEIGHT,
			2f * 256 / SCENE_WIDTH, 2f * 256 / SCENE_HEIGHT, (float) Math.PI / 2, 0, sunShadows);
	}

	/**
	 * Anti-aliased grey ground 1000 units below the camera, with a red block 200 units tall standing on it
	 */
	private static int createScene()
	{
		final int framebuffer = glGenFramebuffers();
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
		final int color = glGenRenderbuffers(), depth = glGenRenderbuffers();
		glBindRenderbuffer(GL_RENDERBUFFER, color);
		glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, GL_RGBA, WIDTH, HEIGHT);
		glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
		glBindRenderbuffer(GL_RENDERBUFFER, depth);
		glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, GL_DEPTH_COMPONENT32F, WIDTH, HEIGHT);
		glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
		assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER));

		glClearColor(GREY / 255f, GREY / 255f, GREY / 255f, 1);
		glClearDepth(SceneFrame.DEPTH_SCALE / 1000);
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		glEnable(GL_SCISSOR_TEST);
		glScissor(X + 128, Y, 24, SCENE_HEIGHT);
		glClearColor(RED / 255f, 0x20 / 255f, 0x20 / 255f, 1);
		glClearDepth(SceneFrame.DEPTH_SCALE / 800);
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		glDisable(GL_SCISSOR_TEST);
		return framebuffer;
	}

	private static int index(int x, int y)
	{
		return ((Y + y) * WIDTH + X + x) * 4;
	}

	private static int red(byte[] pixels, int x, int y)
	{
		return pixels[index(x, y)] & 0xff;
	}

	private byte[] read()
	{
		final int resolved = glCreateFramebuffers(), color = glCreateRenderbuffers();
		glNamedRenderbufferStorage(color, GL_RGBA8, WIDTH, HEIGHT);
		glNamedFramebufferRenderbuffer(resolved, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
		glBlitNamedFramebuffer(framebuffer, resolved, 0, 0, WIDTH, HEIGHT, 0, 0, WIDTH, HEIGHT, GL_COLOR_BUFFER_BIT, GL_NEAREST);
		glBindFramebuffer(GL_READ_FRAMEBUFFER, resolved);
		final ByteBuffer buffer = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4);
		glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, buffer);
		glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
		glDeleteFramebuffers(resolved);
		glDeleteRenderbuffers(color);
		final byte[] pixels = new byte[WIDTH * HEIGHT * 4];
		buffer.get(pixels);
		MemoryUtil.memFree(buffer);
		return pixels;
	}

	/**
	 * Everything is off unless a test turns it on
	 */
	private static class TestConfig implements CinematicGraphicsConfig
	{
		private Look look = Look.ORIGINAL;
		private int occlusion, bounce, shadows, bloom, haze, sharpening;

		@Override
		public int ambientOcclusion()
		{
			return occlusion;
		}

		@Override
		public int bouncedLight()
		{
			return bounce;
		}

		@Override
		public int sunShadows()
		{
			return shadows;
		}

		@Override
		public int bloom()
		{
			return bloom;
		}

		@Override
		public int haze()
		{
			return haze;
		}

		@Override
		public int sharpening()
		{
			return sharpening;
		}

		@Override
		public Look look()
		{
			return look;
		}
	}
}
