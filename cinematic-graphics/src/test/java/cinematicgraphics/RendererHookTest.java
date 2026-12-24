package cinematicgraphics;

import com.google.inject.Guice;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.gpu.GpuPlugin;
import net.runelite.client.ui.overlay.OverlayManager;
import org.junit.After;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import org.junit.Before;
import org.junit.Test;
import static org.lwjgl.opengl.GL45C.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class RendererHookTest
{
	private static final int SIZE = 128;

	@Bind
	private final Client client = mock(Client.class);
	@Bind
	private final ClientThread clientThread = mock(ClientThread.class);
	@Bind
	private final OverlayManager overlayManager = mock(OverlayManager.class);
	@Bind
	private final ConfigManager configManager = mock(ConfigManager.class);
	@Bind
	private final CinematicGraphicsConfig config = new CinematicGraphicsConfig()
	{
	};

	@Inject
	private CinematicGraphicsPlugin plugin;

	private final AtomicReference<DrawCallbacks> renderer = new AtomicReference<>();
	private final Scene scene = mock(Scene.class);
	private GlContext context;
	private int framebuffer;

	@Before
	public void before()
	{
		context = new GlContext();

		framebuffer = glGenFramebuffers();
		glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
		for (int attachment : new int[]{GL_COLOR_ATTACHMENT0, GL_DEPTH_ATTACHMENT})
		{
			final int buffer = glGenRenderbuffers();
			glBindRenderbuffer(GL_RENDERBUFFER, buffer);
			glRenderbufferStorage(GL_RENDERBUFFER, attachment == GL_DEPTH_ATTACHMENT ? GL_DEPTH_COMPONENT32F : GL_RGBA8, SIZE, SIZE);
			glFramebufferRenderbuffer(GL_FRAMEBUFFER, attachment, GL_RENDERBUFFER, buffer);
		}
		glClearColor(.5f, .5f, .5f, 1);
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		glBindFramebuffer(GL_FRAMEBUFFER, 0);

		Guice.createInjector(BoundFieldModule.of(this)).injectMembers(this);
		when(client.getDrawCallbacks()).thenAnswer(i -> renderer.get());
		doAnswer(i ->
		{
			renderer.set(i.getArgument(0));
			return null;
		}).when(client).setDrawCallbacks(any());
		doAnswer(i ->
		{
			i.<Runnable>getArgument(0).run();
			return null;
		}).when(clientThread).invoke(any(Runnable.class));
		when(client.getScale()).thenReturn(512);
		when(client.getViewportWidth()).thenReturn(SIZE);
		when(client.getViewportHeight()).thenReturn(SIZE);
		when(scene.getWorldViewId()).thenReturn(WorldView.TOPLEVEL);
		plugin.startUp();
	}

	@After
	public void after()
	{
		if (context != null)
		{
			context.close();
		}
	}

	@Test
	public void drawsOverGpuPluginScenes()
	{
		final GpuPlugin gpuPlugin = mock(GpuPlugin.class);
		doAnswer(i ->
		{
			glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
			glViewport(0, 0, SIZE, SIZE);
			return null;
		}).when(gpuPlugin).preSceneDraw(any(), any(), anyFloat(), anyFloat(), anyFloat(), anyFloat(), anyFloat(), anyInt(), anyInt(), anyInt(), any());
		doAnswer(i ->
		{
			glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
			return null;
		}).when(gpuPlugin).postSceneDraw(any());

		renderer.set(gpuPlugin);
		plugin.onBeforeRender(new BeforeRender());
		plugin.onBeforeRender(new BeforeRender()); // must not hook twice

		final int before = cornerPixel();
		renderer.get().preSceneDraw(scene, null, 0, 0, 0, 0, 0, 0, 0, 0, Collections.emptySet());
		assertEquals(before, cornerPixel());
		renderer.get().postSceneDraw(scene);
		assertNotEquals(before, cornerPixel());
		assertEquals(0, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));

		plugin.shutDown();
		assertSame(gpuPlugin, renderer.get());
		assertEquals(GL_NO_ERROR, glGetError());
	}

	@Test
	public void drawsOver117HdScenes()
	{
		final DrawCallbacks hd = mock(DrawCallbacks.class);
		renderer.set(hd);
		plugin.onBeforeRender(new BeforeRender());
		assertSame("only the GPU plugin is hooked", hd, renderer.get());

		final int before = cornerPixel();
		plugin.onPluginMessage(new PluginMessage("117hd", "scene-rendered", Map.of(
			"framebuffer", framebuffer, "width", SIZE, "height", SIZE)));
		assertNotEquals(before, cornerPixel());

		plugin.shutDown();
		assertEquals(GL_NO_ERROR, glGetError());
	}

	private int cornerPixel()
	{
		glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
		final int[] pixel = new int[1];
		glReadPixels(0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
		glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
		return pixel[0];
	}
}
