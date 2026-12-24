package cinematicgraphics;

import java.awt.Canvas;
import java.awt.GraphicsEnvironment;
import javax.swing.JFrame;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;
import net.runelite.rlawt.AWTContext;
import org.lwjgl.opengl.GL;

/**
 * An OpenGL context created the way the GPU plugin does it. Skips the test where there is no display or OpenGL 4.5.
 */
class GlContext implements AutoCloseable
{
	private final JFrame frame;
	private final AWTContext context;

	GlContext()
	{
		assumeFalse("needs a display", GraphicsEnvironment.isHeadless());

		frame = new JFrame();
		final Canvas canvas = new Canvas();
		canvas.setSize(64, 64);
		frame.add(canvas);
		frame.pack();
		frame.setVisible(true);

		AWTContext.loadNatives();
		synchronized (canvas.getTreeLock())
		{
			context = new AWTContext(canvas);
			context.configurePixelFormat(0, 0, 0);
		}
		context.createGLContext();
		if (!GL.createCapabilities().OpenGL45)
		{
			close();
			assumeTrue("needs OpenGL 4.5", false);
		}
	}

	@Override
	public void close()
	{
		GL.setCapabilities(null);
		context.destroy();
		frame.dispose();
	}
}
