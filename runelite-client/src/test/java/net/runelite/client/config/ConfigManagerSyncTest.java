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
import com.google.inject.Guice;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Named;
import net.runelite.api.Client;
import net.runelite.client.RuneLite;
import net.runelite.client.account.AccountSession;
import net.runelite.client.account.SessionManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.SessionOpen;
import net.runelite.http.api.config.ConfigPatchResult;
import net.runelite.http.api.config.Configuration;
import net.runelite.http.api.config.Profile;
import org.junit.After;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.Mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.Silent.class)
public class ConfigManagerSyncTest
{
	private static final long ID = 100;
	private static final long OTHER_ID = 200;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Mock
	@Bind
	EventBus eventBus;

	@Mock
	@Bind
	ScheduledExecutorService executor;

	@Mock
	@Bind
	RuneLiteConfig runeliteConfig;

	@Bind
	@Named("sessionfile")
	File sessionfile = RuneLite.DEFAULT_SESSION_FILE;

	@Bind
	@Named("profile")
	@Nullable
	String profile;

	@Mock
	@Bind
	Client client;

	@Mock
	@Bind
	ConfigClient configClient;

	@Mock
	@Bind
	SessionManager sessionManager;

	@Bind
	ProfileManager profileManager = new ProfileManager(new Gson());

	@Inject
	ConfigManager manager;

	@Before
	public void before() throws IOException
	{
		ProfileManager.setProfilesDir(folder.getRoot());

		try (ProfileManager.Lock lock = profileManager.lock())
		{
			ConfigProfile p = lock.createProfile("main", ID);
			p.setSync(true);
			p.setRev(5);
			p.setActive(true);

			ConfigProfile other = lock.createProfile("other", OTHER_ID);
			other.setSync(true);
			other.setRev(1);
		}
		ConfigData data = saved("main", ID);
		data.setProperty("test.key", "saved");
		data.patch(data.swapChanges());

		when(sessionManager.getAccountSession()).thenReturn(new AccountSession(UUID.randomUUID(), Instant.now(), "user"));
		when(configClient.patch(any(), anyLong())).thenReturn(CompletableFuture.completedFuture(null));
		remoteProfile("main", 5);

		Guice.createInjector(BoundFieldModule.of(this)).injectMembers(this);
	}

	@After
	public void after()
	{
		ProfileManager.setProfilesDir(new File(RuneLite.RUNELITE_DIR, "profiles2"));
	}

	private void remoteProfile(String name, long rev) throws IOException
	{
		when(configClient.profiles()).thenReturn(Arrays.asList(profile(ID, name, rev), profile(OTHER_ID, "other", 2)));
	}

	private static Profile profile(long id, String name, long rev)
	{
		return new Profile(id, name, rev);
	}

	private static ConfigPatchResult patchResult(long rev)
	{
		return new ConfigPatchResult(rev, Collections.emptyList());
	}

	private ConfigData saved(String name, long id)
	{
		return new ConfigData(new File(folder.getRoot(), name + "-" + id + ".properties"));
	}

	private long savedRev()
	{
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			return lock.findProfile(ID).getRev();
		}
	}

	@Test
	public void testRemoteRenameKeepsSettings() throws IOException
	{
		remoteProfile("renamed", 5);
		manager.load();

		assertEquals("renamed", manager.getProfile().getName());
		assertEquals("saved", manager.getConfiguration("test", "key"));
	}

	@Test
	public void testRemoteRenameOfActiveProfile() throws IOException
	{
		manager.load();

		// renamed on another client, before logging in on this one
		remoteProfile("renamed", 5);
		manager.onSessionOpen(new SessionOpen());

		manager.setConfiguration("test", "key", "changed");
		manager.setConfiguration("test", "key2", "new");
		manager.sendConfig();

		ConfigData data = saved("renamed", ID);
		assertEquals("changed", data.getProperty("test.key"));
		assertEquals("new", data.getProperty("test.key2"));
		assertFalse(new File(folder.getRoot(), "main-" + ID + ".properties").exists());
	}

	@Test
	public void testSaveDoesNotWaitForUpload() throws Exception
	{
		manager.load();
		CompletableFuture<ConfigPatchResult> upload = new CompletableFuture<>();
		when(configClient.patch(any(), eq(ID))).thenReturn(upload);

		manager.setConfiguration("test", "key", "changed");
		CompletableFuture<Void> send = CompletableFuture.runAsync(manager::sendConfig);
		verify(configClient, timeout(5000)).patch(any(), eq(ID));

		// the server hasn't responded yet, but the settings are on disk, and the profiles can be used
		assertEquals("changed", saved("main", ID).getProperty("test.key"));
		assertEquals(-1L, (long) CompletableFuture.supplyAsync(this::savedRev).get(5, TimeUnit.SECONDS));
		assertFalse(send.isDone());

		upload.complete(patchResult(6));
		send.get(5, TimeUnit.SECONDS);
		assertEquals(6, savedRev());
	}

	@Test
	public void testConfigReplacedDuringUploadIsNotCurrent() throws Exception
	{
		manager.load();
		CompletableFuture<ConfigPatchResult> upload = new CompletableFuture<>();
		when(configClient.patch(any(), eq(ID))).thenReturn(upload);

		manager.setConfiguration("test", "key", "changed");
		CompletableFuture<Void> send = CompletableFuture.runAsync(manager::sendConfig);
		verify(configClient, timeout(5000)).patch(any(), eq(ID));

		// another client replaces the config with the remote, from before the upload
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			lock.findProfile(ID).setRev(5);
			lock.dirty();
		}

		upload.complete(patchResult(6));
		send.get(5, TimeUnit.SECONDS);
		assertEquals(5, savedRev());
	}

	@Test
	public void testUploadsAreInOrder() throws Exception
	{
		manager.load();
		CompletableFuture<ConfigPatchResult> first = new CompletableFuture<>();
		when(configClient.patch(any(), eq(ID)))
			.thenReturn(first)
			.thenReturn(CompletableFuture.completedFuture(patchResult(7)));

		manager.setConfiguration("test", "key", "first");
		CompletableFuture<Void> send1 = CompletableFuture.runAsync(manager::sendConfig);
		verify(configClient, timeout(5000)).patch(any(), eq(ID));

		manager.setConfiguration("test", "key", "second");
		CompletableFuture<Void> send2 = CompletableFuture.runAsync(manager::sendConfig);
		// the second must not be sent until the first is done
		Thread.sleep(200);
		verify(configClient).patch(any(), eq(ID));

		first.complete(patchResult(6));
		CompletableFuture.allOf(send1, send2).get(5, TimeUnit.SECONDS);
		assertEquals(7, savedRev());
		assertEquals("second", saved("main", ID).getProperty("test.key"));
	}

	@Test
	public void testRevMismatchInvalidates()
	{
		manager.load();
		when(configClient.patch(any(), eq(ID))).thenReturn(CompletableFuture.completedFuture(patchResult(9)));

		manager.setConfiguration("test", "key", "changed");
		manager.sendConfig();

		assertEquals(-1, savedRev());
	}

	@Test
	public void testFailedUploadIsSavedToDisk()
	{
		manager.load();
		CompletableFuture<ConfigPatchResult> upload = new CompletableFuture<>();
		upload.completeExceptionally(new IOException("test"));
		when(configClient.patch(any(), eq(ID))).thenReturn(upload);

		manager.setConfiguration("test", "key", "changed");
		manager.sendConfig();

		assertEquals(-1, savedRev());
		assertEquals("changed", saved("main", ID).getProperty("test.key"));
	}

	@Test
	public void testRenameWhileSwitchingProfile() throws IOException
	{
		ConfigData data = saved("other", OTHER_ID);
		data.setProperty("test.key", "other");
		data.patch(data.swapChanges());

		manager.load();
		when(configClient.get(OTHER_ID)).thenAnswer(a ->
		{
			try (ProfileManager.Lock lock = profileManager.lock())
			{
				lock.renameProfile(lock.findProfile(OTHER_ID), "renamed");
			}
			throw new IOException("test");
		});

		ConfigProfile other;
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			other = lock.findProfile(OTHER_ID);
		}
		manager.switchProfile(other);

		assertEquals("renamed", manager.getProfile().getName());
		assertEquals("other", manager.getConfiguration("test", "key"));
	}

	@Test
	public void testSwitchProfileFetchesRemoteWithoutLock() throws IOException
	{
		manager.load();
		when(configClient.get(OTHER_ID)).thenAnswer(a ->
		{
			CompletableFuture.supplyAsync(this::savedRev).get(5, TimeUnit.SECONDS);
			Configuration configuration = new Configuration();
			configuration.setConfig(Collections.singletonMap("test.key", "remote"));
			configuration.setRev(2);
			return configuration;
		});

		ConfigProfile other;
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			other = lock.findProfile(OTHER_ID);
		}
		manager.switchProfile(other);

		assertEquals("remote", manager.getConfiguration("test", "key"));
		try (ProfileManager.Lock lock = profileManager.lock())
		{
			assertEquals(2, lock.findProfile(OTHER_ID).getRev());
		}
	}
}
