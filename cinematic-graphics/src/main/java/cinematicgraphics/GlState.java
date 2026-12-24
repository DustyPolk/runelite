package cinematicgraphics;

import static org.lwjgl.opengl.GL45C.*;

/**
 * Saves the parts of the renderer's OpenGL state that {@link PostProcessor} changes, so that the renderer finds
 * everything as it left it.
 */
class GlState implements AutoCloseable
{
	static final int TEXTURE_UNITS = 5;

	private static final int GL_BLEND_COLOR = 0x8005; // missing from LWJGL

	private static final int[] CAPABILITIES = {
		GL_BLEND, GL_CULL_FACE, GL_DEPTH_TEST, GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_FRAMEBUFFER_SRGB,
		GL_SAMPLE_ALPHA_TO_COVERAGE, GL_SAMPLE_MASK, GL_COLOR_LOGIC_OP, GL_RASTERIZER_DISCARD
	};

	private final boolean[] enabled = new boolean[CAPABILITIES.length];
	private final int[] viewport = new int[4];
	private final int[] colorMask = new int[4];
	private final int[] polygonMode = new int[2];
	private final float[] blendColor = new float[4];
	private final int[] textures = new int[TEXTURE_UNITS];
	private final int[] samplers = new int[TEXTURE_UNITS];
	private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
	private final int program = glGetInteger(GL_CURRENT_PROGRAM);
	private final int vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
	private final int drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
	private final int readFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
	private final int blendSrcRgb = glGetInteger(GL_BLEND_SRC_RGB);
	private final int blendDstRgb = glGetInteger(GL_BLEND_DST_RGB);
	private final int blendSrcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
	private final int blendDstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
	private final int blendEquationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
	private final int blendEquationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);

	GlState()
	{
		glGetIntegerv(GL_VIEWPORT, viewport);
		glGetIntegerv(GL_COLOR_WRITEMASK, colorMask);
		glGetIntegerv(GL_POLYGON_MODE, polygonMode);
		glGetFloatv(GL_BLEND_COLOR, blendColor);
		for (int i = 0; i < TEXTURE_UNITS; ++i)
		{
			glActiveTexture(GL_TEXTURE0 + i);
			textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
			samplers[i] = glGetInteger(GL_SAMPLER_BINDING);
			glBindSampler(i, 0);
		}
		for (int i = 0; i < CAPABILITIES.length; ++i)
		{
			enabled[i] = glIsEnabled(CAPABILITIES[i]);
			glDisable(CAPABILITIES[i]);
		}
		glColorMask(true, true, true, true);
		glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
		glBlendEquation(GL_FUNC_ADD);
	}

	@Override
	public void close()
	{
		for (int i = 0; i < CAPABILITIES.length; ++i)
		{
			if (enabled[i])
			{
				glEnable(CAPABILITIES[i]);
			}
			else
			{
				glDisable(CAPABILITIES[i]);
			}
		}
		for (int i = 0; i < TEXTURE_UNITS; ++i)
		{
			// glBindTextureUnit(i, 0) would also unbind the renderer's texture arrays
			glActiveTexture(GL_TEXTURE0 + i);
			glBindTexture(GL_TEXTURE_2D, textures[i]);
			glBindSampler(i, samplers[i]);
		}
		glActiveTexture(activeTexture);
		glUseProgram(program);
		glBindVertexArray(vertexArray);
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFramebuffer);
		glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer);
		glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
		glColorMask(colorMask[0] != 0, colorMask[1] != 0, colorMask[2] != 0, colorMask[3] != 0);
		glPolygonMode(GL_FRONT_AND_BACK, polygonMode[0]);
		glBlendColor(blendColor[0], blendColor[1], blendColor[2], blendColor[3]);
		glBlendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
		glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha);
	}
}
