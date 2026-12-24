package cinematicgraphics;

import com.google.common.io.Resources;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import static org.lwjgl.opengl.GL45C.*;

/**
 * A full-screen shader pass
 */
class Program
{
	private final int id;
	private final Map<String, Integer> uniforms = new HashMap<>();

	Program(String fragmentShader)
	{
		int vertex = 0, fragment = 0;
		id = glCreateProgram();
		boolean ok = false;
		try
		{
			vertex = compile(GL_VERTEX_SHADER, "fullscreen_vert.glsl", "");
			fragment = compile(GL_FRAGMENT_SHADER, fragmentShader, load("common.glsl"));
			glAttachShader(id, vertex);
			glAttachShader(id, fragment);
			glLinkProgram(id);
			if (glGetProgrami(id, GL_LINK_STATUS) == GL_FALSE)
			{
				throw new IllegalStateException(fragmentShader + ": " + glGetProgramInfoLog(id));
			}
			ok = true;
		}
		finally
		{
			glDeleteShader(vertex);
			glDeleteShader(fragment);
			if (!ok)
			{
				glDeleteProgram(id);
			}
		}
	}

	private static int compile(int type, String file, String prelude)
	{
		int shader = glCreateShader(type);
		glShaderSource(shader, "#version 450 core\n", prelude, "\n#line 1\n", load(file));
		glCompileShader(shader);
		if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
		{
			String log = glGetShaderInfoLog(shader);
			glDeleteShader(shader);
			throw new IllegalStateException(file + ": " + log);
		}
		return shader;
	}

	private static String load(String file)
	{
		try
		{
			return Resources.toString(Resources.getResource(Program.class, file), StandardCharsets.UTF_8);
		}
		catch (IOException ex)
		{
			throw new IllegalStateException("missing shader " + file, ex);
		}
	}

	private int uniform(String name)
	{
		return uniforms.computeIfAbsent(name, n -> glGetUniformLocation(id, n));
	}

	Program set(String name, float x)
	{
		glProgramUniform1f(id, uniform(name), x);
		return this;
	}

	Program set(String name, float x, float y)
	{
		glProgramUniform2f(id, uniform(name), x, y);
		return this;
	}

	Program set(String name, float x, float y, float z)
	{
		glProgramUniform3f(id, uniform(name), x, y, z);
		return this;
	}

	Program set(String name, int x)
	{
		glProgramUniform1i(id, uniform(name), x);
		return this;
	}

	void draw()
	{
		glUseProgram(id);
		glDrawArrays(GL_TRIANGLES, 0, 3);
	}

	void free()
	{
		glDeleteProgram(id);
	}
}
