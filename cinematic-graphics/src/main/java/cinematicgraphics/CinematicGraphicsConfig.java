package cinematicgraphics;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(CinematicGraphicsConfig.GROUP)
public interface CinematicGraphicsConfig extends Config
{
	String GROUP = "cinematicgraphics";

	@ConfigItem(
		keyName = "quality",
		name = "Quality",
		description = "How much GPU time to spend on occlusion, bounced light and sun shadows.",
		position = 1
	)
	default Quality quality()
	{
		return Quality.HIGH;
	}

	@Range(max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "ambientOcclusion",
		name = "Ambient occlusion",
		description = "Darkens corners, creases and the ground around objects. 0 turns it off.",
		position = 2
	)
	default int ambientOcclusion()
	{
		return 80;
	}

	@Range(max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "bouncedLight",
		name = "Bounced light",
		description = "Lets surfaces pick up color from what is next to them. 0 turns it off.",
		position = 3
	)
	default int bouncedLight()
	{
		return 50;
	}

	@Range(max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "sunShadows",
		name = "Sun shadows",
		description = "Shadows cast by whatever is on screen. 0 turns it off.<br>"
			+ "Not used underground, or with 117 HD, which has real shadow maps.",
		position = 4
	)
	default int sunShadows()
	{
		return 75;
	}

	@Range(max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "bloom",
		name = "Bloom",
		description = "Glow around bright things such as fire and spells. 0 turns it off.",
		position = 5
	)
	default int bloom()
	{
		return 40;
	}

	@Range(max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "haze",
		name = "Distance haze",
		description = "Softens distant scenery. 0 turns it off.",
		position = 6
	)
	default int haze()
	{
		return 25;
	}

	@Range(max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "sharpening",
		name = "Sharpening",
		description = "Brings out texture detail. 0 turns it off.",
		position = 7
	)
	default int sharpening()
	{
		return 30;
	}

	@ConfigItem(
		keyName = "look",
		name = "Look",
		description = "Color grading applied to the scene. The interface is never changed.",
		position = 8
	)
	default Look look()
	{
		return Look.CINEMATIC;
	}

	@ConfigItem(
		keyName = "showGpuTime",
		name = "Show GPU time",
		description = "Shows how long these effects take on your graphics card each frame.",
		position = 9
	)
	default boolean showGpuTime()
	{
		return false;
	}
}
