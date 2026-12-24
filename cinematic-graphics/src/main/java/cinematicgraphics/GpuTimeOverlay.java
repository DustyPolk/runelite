package cinematicgraphics;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;

class GpuTimeOverlay extends OverlayPanel
{
	private final CinematicGraphicsPlugin plugin;
	private final CinematicGraphicsConfig config;

	@Inject
	private GpuTimeOverlay(CinematicGraphicsPlugin plugin, CinematicGraphicsConfig config)
	{
		super(plugin);
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showGpuTime())
		{
			return null;
		}

		panelComponent.getChildren().add(LineComponent.builder()
			.left("Cinematic Graphics")
			.right(String.format("%.2f ms", plugin.getGpuMillis()))
			.build());
		return super.render(graphics);
	}
}
