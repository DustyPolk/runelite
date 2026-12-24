/*
 * Copyright (c) 2026, RuneLite contributors
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import net.runelite.client.config.ConfigManager;
import okhttp3.OkHttpClient;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.Mock;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.Silent.class)
public class UpdaterTest
{
	private static final String CHECKSUM = "checksum";

	@Mock
	private ConfigManager configManager;

	private final Map<String, Object> config = new HashMap<>();
	private Updater updater;

	@Before
	public void before()
	{
		when(configManager.getConfiguration(eq("runelite"), anyString())).thenAnswer(a -> config.get(a.<String>getArgument(1)));
		when(configManager.getConfiguration(eq("runelite"), anyString(), any(Class.class))).thenAnswer(a -> config.get(a.<String>getArgument(1)));
		doAnswer(a -> config.put(a.getArgument(1), a.getArgument(2)))
			.when(configManager).setConfiguration(eq("runelite"), anyString(), any(Object.class));
		doAnswer(a -> config.put(a.getArgument(1), a.getArgument(2)))
			.when(configManager).setConfiguration(eq("runelite"), anyString(), anyString());

		updater = new Updater(new OkHttpClient(), null, configManager, false);
	}

	@Test
	public void testBackoffGrowsWithEachAttempt()
	{
		assertFalse(updater.inBackoff(CHECKSUM));

		for (int attempt = 1; attempt <= 11; ++attempt)
		{
			updater.recordAttempt(CHECKSUM);
			int hours = 1 << Math.min(9, attempt);
			assertBackoff(true, attempt, Duration.ofHours(hours).minusMinutes(5));
			assertBackoff(false, attempt, Duration.ofHours(hours).plusMinutes(5));
		}
	}

	@Test
	public void testNoBackoffForNewUpdate()
	{
		updater.recordAttempt(CHECKSUM);
		assertFalse(updater.inBackoff("other"));
	}

	@Test
	public void testBackoffRestartsForNewUpdate()
	{
		for (int i = 0; i < 5; ++i)
		{
			updater.recordAttempt("previous");
		}

		updater.recordAttempt(CHECKSUM);
		assertBackoff(true, 1, Duration.ofMinutes(115));
		assertBackoff(false, 1, Duration.ofMinutes(125));
	}

	private void assertBackoff(boolean expected, int attempt, Duration sinceAttempt)
	{
		config.put("updateAttemptTime", System.currentTimeMillis() - sinceAttempt.toMillis());
		assertEquals("attempt " + attempt + " after " + sinceAttempt, expected, updater.inBackoff(CHECKSUM));
	}
}
