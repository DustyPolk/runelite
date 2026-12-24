package cinematicgraphics;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Color grading presets
 */
@Getter
@RequiredArgsConstructor
public enum Look
{
	ORIGINAL("Original", 1f, 0f, 0f, 0f, 0f),
	NATURAL("Natural", 1.1f, .15f, .15f, .15f, .1f),
	CINEMATIC("Cinematic", 1.35f, .35f, .2f, .35f, .3f),
	VIVID("Vivid", 1.25f, .3f, .5f, .1f, .1f);

	private final String name;
	private final float exposure;
	private final float contrast;
	private final float vibrance;
	/**
	 * Warm highlights and cool shadows
	 */
	private final float splitTone;
	private final float vignette;

	@Override
	public String toString()
	{
		return name;
	}
}
