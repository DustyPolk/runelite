package cinematicgraphics;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import net.runelite.api.hooks.DrawCallbacks;
import static org.junit.Assert.assertEquals;
import org.junit.Test;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;

public class ForwardingDrawCallbacksTest
{
	/**
	 * Also catches callbacks added by a RuneLite update
	 */
	@Test
	public void everyCallbackReachesTheRenderer() throws Exception
	{
		for (Method method : DrawCallbacks.class.getMethods())
		{
			if (Modifier.isStatic(method.getModifiers()))
			{
				continue;
			}

			final DrawCallbacks renderer = Mockito.mock(DrawCallbacks.class);
			final Object[] args = new Object[method.getParameterCount()];
			for (int i = 0; i < args.length; ++i)
			{
				args[i] = zero(method.getParameterTypes()[i]);
			}
			method.invoke(new ForwardingDrawCallbacks(renderer), args);

			final Invocation call = Mockito.mockingDetails(renderer).getInvocations().iterator().next();
			assertEquals(method, call.getMethod());
		}
	}

	private static Object zero(Class<?> type)
	{
		if (type == int.class)
		{
			return 0;
		}
		if (type == long.class)
		{
			return 0L;
		}
		if (type == float.class)
		{
			return 0f;
		}
		return type == double.class ? 0d : null;
	}
}
