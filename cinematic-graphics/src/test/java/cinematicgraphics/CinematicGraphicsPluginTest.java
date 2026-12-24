package cinematicgraphics;

import java.util.ArrayList;
import java.util.List;
import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;
import net.runelite.client.plugins.Plugin;

/**
 * Starts the released RuneLite client with this plugin, and with 117 HD if it is on the classpath
 */
public class CinematicGraphicsPluginTest
{
	@SuppressWarnings("unchecked")
	public static void main(String[] args) throws Exception
	{
		final List<Class<? extends Plugin>> plugins = new ArrayList<>();
		plugins.add(CinematicGraphicsPlugin.class);
		try
		{
			plugins.add(Class.forName("rs117.hd.HdPlugin").asSubclass(Plugin.class));
		}
		catch (ClassNotFoundException ex)
		{
			System.out.println("Running without 117 HD");
		}
		ExternalPluginManager.loadBuiltin(plugins.toArray(new Class[0]));
		RuneLite.main(args);
	}
}
