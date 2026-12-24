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
package net.runelite.client.config;

import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.runelite.client.RuneLite;
import org.junit.After;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ProfileManagerTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private final ProfileManager profileManager = new ProfileManager(new Gson());

	@Before
	public void before()
	{
		ProfileManager.setProfilesDir(folder.getRoot());
	}

	@After
	public void after()
	{
		ProfileManager.setProfilesDir(new File(RuneLite.RUNELITE_DIR, "profiles2"));
	}

	private File write(String name, String contents, long lastModified) throws IOException
	{
		File file = new File(folder.getRoot(), name);
		Files.write(file.toPath(), contents.getBytes(StandardCharsets.UTF_8));
		assertTrue(file.setLastModified(lastModified));
		return file;
	}

	@Test
	public void testLockExcludesOtherThreads() throws Exception
	{
		CompletableFuture<Void> other;
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			other = CompletableFuture.runAsync(() ->
			{
				try (ProfileManager.Lock otherLock = profileManager.lock())
				{
					otherLock.createProfile("second", 2);
				}
			});
			try
			{
				other.get(200, TimeUnit.MILLISECONDS);
				fail("lock is not exclusive");
			}
			catch (TimeoutException ignored)
			{
			}

			lock.createProfile("first", 1);
		}
		other.get(5, TimeUnit.SECONDS);

		try (ProfileManager.Lock lock = profileManager.lock())
		{
			assertNotNull(lock.findProfile(1));
			assertNotNull(lock.findProfile(2));
		}
	}

	@Test
	public void testNestedLockFails()
	{
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			try
			{
				profileManager.lock();
				fail("nested lock is allowed");
			}
			catch (IllegalStateException ignored)
			{
			}
			lock.createProfile("first", 1);
		}

		try (ProfileManager.Lock lock = profileManager.lock())
		{
			assertNotNull(lock.findProfile(1));
		}
	}

	@Test
	public void testFailedRenameKeepsConfigFile() throws IOException
	{
		File file = write("main-1.properties", "a.b=c", 1_000_000L);
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			ConfigProfile profile = lock.createProfile("main", 1);
			lock.renameProfile(profile, "bad\0name");
			assertEquals("main", profile.getName());
			lock.renameProfile(profile, "missing/directory");
			assertEquals("main", profile.getName());
		}
		assertTrue(file.exists());
	}

	@Test
	public void testNoProfiles()
	{
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			assertTrue(lock.getProfiles().isEmpty());
		}
		assertFalse(new File(folder.getRoot(), "profiles.json.corrupt").exists());
	}

	@Test
	public void testRecoverEmpty() throws IOException
	{
		testRecover("");
	}

	@Test
	public void testRecoverTruncated() throws IOException
	{
		testRecover("{\"profiles\":[{\"id\":100,\"name\":\"def");
	}

	@Test
	public void testRecoverZeroed() throws IOException
	{
		testRecover("\0\0\0\0\0\0\0\0");
	}

	private void testRecover(String corrupt) throws IOException
	{
		write("profiles.json", corrupt, 1_000_000L);
		write("default-100.properties", "a.b=c", 1_000_000L);
		write("boss-setup-200.properties", "a.b=c", 3_000_000L);
		// left behind by a rename
		write("old name-200.properties", "a.b=c", 2_000_000L);
		write("$rsprofile--1.properties", "a.b=c", 4_000_000L);
		write("unrelated.properties", "a.b=c", 5_000_000L);

		// twice, to check that the recovered profiles are saved
		for (int i = 0; i < 2; ++i)
		{
			try (ProfileManager.Lock lock = profileManager.lock())
			{
				assertEquals(3, lock.getProfiles().size());
				assertEquals("default", lock.findProfile(100).getName());
				assertFalse(lock.findProfile(100).isActive());
				assertEquals("boss-setup", lock.findProfile(200).getName());
				assertTrue(lock.findProfile(200).isActive());
				assertEquals("$rsprofile", lock.findProfile(-1).getName());
				assertFalse(lock.findProfile(-1).isActive());
				assertNull(lock.findProfile("unrelated"));
			}
		}

		byte[] backup = Files.readAllBytes(new File(folder.getRoot(), "profiles.json.corrupt").toPath());
		assertEquals(corrupt, new String(backup, StandardCharsets.UTF_8));
	}
}
