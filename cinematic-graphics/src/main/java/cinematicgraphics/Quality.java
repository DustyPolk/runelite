package cinematicgraphics;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Quality
{
	MEDIUM("Medium", 2, 2, 6, 16),
	HIGH("High", 1, 2, 8, 24),
	ULTRA("Ultra", 1, 4, 12, 40);

	private final String name;
	/**
	 * Lighting is computed at 1/divisor of the scene resolution
	 */
	private final int divisor;
	/**
	 * Directions searched for occluders, per pixel
	 */
	private final int slices;
	/**
	 * Samples taken each way along a direction
	 */
	private final int steps;
	private final int shadowSteps;

	@Override
	public String toString()
	{
		return name;
	}
}
