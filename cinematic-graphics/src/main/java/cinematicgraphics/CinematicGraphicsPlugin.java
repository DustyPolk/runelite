package cinematicgraphics;

import com.google.inject.Provides;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Projection;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.gpu.GpuPlugin;
import net.runelite.client.ui.overlay.OverlayManager;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import static org.lwjgl.opengl.GL45C.*;

@PluginDescriptor(
	name = "Cinematic Graphics",
	description = "Ambient occlusion, bounced light, sun shadows, bloom, haze and color grading. Needs the GPU plugin, or a 117 HD build that announces its frames",
	tags = {"graphics", "shaders", "gpu", "hd", "lighting", "bloom", "ssao", "shadows"},
	loadInSafeMode = false
)
@Slf4j
public class CinematicGraphicsPlugin extends Plugin
{
	// Sent by 117 HD between drawing the scene and showing it
	private static final String HD_NAMESPACE = "117hd";
	private static final String HD_SCENE_RENDERED = "scene-rendered";

	private static final int UNDERGROUND_Y = 6400;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private CinematicGraphicsConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private GpuTimeOverlay overlay;

	private PostProcessor postProcessor;
	private GLCapabilities context;
	private boolean failed;

	@Provides
	CinematicGraphicsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(CinematicGraphicsConfig.class);
	}

	@Override
	protected void startUp()
	{
		failed = false;
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		clientThread.invoke(() ->
		{
			final DrawCallbacks callbacks = client.getDrawCallbacks();
			if (callbacks instanceof GpuPluginHook)
			{
				client.setDrawCallbacks(((GpuPluginHook) callbacks).delegate);
			}
			// Without a renderer the context is gone, and everything in it
			if (callbacks != null && postProcessor != null && context == GL.getCapabilities())
			{
				postProcessor.free();
			}
			postProcessor = null;
			context = null;
		});
	}

	float getGpuMillis()
	{
		return postProcessor == null ? 0 : postProcessor.getGpuMillis();
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		// The GPU plugin sets itself as the renderer whenever it starts
		final DrawCallbacks callbacks = client.getDrawCallbacks();
		if (callbacks instanceof GpuPlugin)
		{
			client.setDrawCallbacks(new GpuPluginHook(callbacks));
		}
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		if (!HD_NAMESPACE.equals(message.getNamespace()) || !HD_SCENE_RENDERED.equals(message.getName()))
		{
			return;
		}

		final Map<String, Object> data = message.getData();
		final Object framebuffer = data.get("framebuffer"), width = data.get("width"), height = data.get("height");
		if (framebuffer instanceof Integer && width instanceof Integer && height instanceof Integer)
		{
			render((int) framebuffer, new int[]{0, 0, (int) width, (int) height}, false);
		}
	}

	private void render(int framebuffer, int[] viewport, boolean needsSunShadows)
	{
		if (failed)
		{
			return;
		}

		try
		{
			final GLCapabilities current = GL.getCapabilities();
			if (context != current)
			{
				// The renderer was restarted, which destroyed everything in the old context
				postProcessor = null;
				context = current;
				if (!current.OpenGL45)
				{
					throw new IllegalStateException("OpenGL 4.5 is required, but the driver has " + glGetString(GL_VERSION));
				}
				postProcessor = new PostProcessor();
			}

			postProcessor.process(new SceneFrame(
				framebuffer,
				viewport[0], viewport[1], viewport[2], viewport[3],
				2f * client.getScale() / client.getViewportWidth(),
				2f * client.getScale() / client.getViewportHeight(),
				client.getCameraFpPitch(), client.getCameraFpYaw(),
				needsSunShadows && !isUnderground()
			), config);
		}
		catch (RuntimeException ex)
		{
			failed = true;
			log.error("Effects are off until the plugin is restarted", ex);
		}
	}

	private boolean isUnderground()
	{
		final Player player = client.getLocalPlayer();
		return player != null && WorldPoint.fromLocalInstance(client, player.getLocalLocation()).getY() >= UNDERGROUND_Y;
	}

	/**
	 * Sits between the game and the GPU plugin to draw over each scene as soon as it is finished
	 */
	private class GpuPluginHook extends ForwardingDrawCallbacks
	{
		private final int[] viewport = new int[4];
		private int framebuffer;

		private GpuPluginHook(DrawCallbacks gpuPlugin)
		{
			super(gpuPlugin);
		}

		@Override
		public void preSceneDraw(
			Scene scene, Projection entityProjection,
			float cameraX, float cameraY, float cameraZ, float cameraPitch, float cameraYaw,
			int minLevel, int level, int maxLevel, Set<Integer> hideRoofIds)
		{
			super.preSceneDraw(scene, entityProjection, cameraX, cameraY, cameraZ, cameraPitch, cameraYaw,
				minLevel, level, maxLevel, hideRoofIds);
			if (scene.getWorldViewId() == WorldView.TOPLEVEL)
			{
				framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
				glGetIntegerv(GL_VIEWPORT, viewport);
			}
		}

		@Override
		public void postSceneDraw(Scene scene)
		{
			super.postSceneDraw(scene);
			// 0 is the window itself, which means that the scene wasn't drawn
			if (scene.getWorldViewId() == WorldView.TOPLEVEL && framebuffer != 0)
			{
				render(framebuffer, viewport, true);
			}
		}
	}
}
