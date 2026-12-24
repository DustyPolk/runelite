/*
 * Copyright (c) 2023, Adam <Adam@sigterm.info>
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

import com.google.common.annotations.VisibleForTesting;
import com.google.common.primitives.Longs;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;

@Singleton
@RequiredArgsConstructor(onConstructor = @__(@Inject))
@Slf4j
public class ProfileManager
{
	// <name>-<id>.properties, where the id may be negative
	private static final Pattern PROFILE_FILE_PATTERN = Pattern.compile("(.*?)-(-?\\d+)\\.properties");

	private static File profilesDir;

	private final Gson gson;

	// File locks are held on behalf of the entire JVM, and so can't exclude other threads in this client
	private final ReentrantLock threadLock = new ReentrantLock();

	static
	{
		setProfilesDir(new File(RuneLite.RUNELITE_DIR, "profiles2"));
	}

	@VisibleForTesting
	static void setProfilesDir(File dir)
	{
		dir.mkdirs();
		profilesDir = dir;
	}

	public class Lock implements AutoCloseable
	{
		private final File lockFile;
		private final FileOutputStream lockOut;
		private final FileChannel lockChannel;
		private final List<ConfigProfile> profiles;
		private boolean modified = false;

		@SneakyThrows
		public Lock()
		{
			if (threadLock.isHeldByCurrentThread())
			{
				// a nested lock would have its own copy of the profiles, which the outer lock would then overwrite
				throw new IllegalStateException("profile lock is already held by this thread");
			}

			threadLock.lock();
			FileOutputStream out = null;
			try
			{
				lockFile = new File(profilesDir, "profiles.lck");
				out = new FileOutputStream(lockFile);
				lockOut = out;
				lockChannel = lockOut.getChannel();
				lockChannel.lock();
				profiles = new ArrayList<>(load());
			}
			catch (Throwable t)
			{
				try
				{
					if (out != null)
					{
						out.close();
					}
				}
				finally
				{
					threadLock.unlock();
				}
				throw t;
			}
		}

		private List<ConfigProfile> load()
		{
			File profilesFile = new File(profilesDir, "profiles.json");
			try (FileInputStream in = new FileInputStream(profilesFile))
			{
				Profiles profilesData = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Profiles.class);
				if (profilesData != null && profilesData.getProfiles() != null)
				{
					return profilesData.getProfiles();
				}
				log.error("profiles file is empty");
			}
			catch (FileNotFoundException ex)
			{
				return Collections.emptyList();
			}
			catch (IOException | JsonParseException e)
			{
				log.error("unable to read profiles", e);
			}

			return recover(profilesFile);
		}

		/**
		 * Rebuild the profile list from the profile properties files on disk. The sync state, order, and
		 * rsprofile defaults are lost. Previously deleted profiles, whose files are kept as a backup, are restored.
		 */
		private List<ConfigProfile> recover(File profilesFile)
		{
			try
			{
				Files.copy(profilesFile.toPath(), new File(profilesDir, "profiles.json.corrupt").toPath(), StandardCopyOption.REPLACE_EXISTING);
			}
			catch (IOException e)
			{
				log.warn("unable to backup corrupt profiles", e);
			}

			File[] files = profilesDir.listFiles((dir, name) -> PROFILE_FILE_PATTERN.matcher(name).matches());
			if (files == null)
			{
				return Collections.emptyList();
			}

			// most recently used first
			Map<File, Long> lastModified = new HashMap<>();
			for (File file : files)
			{
				lastModified.put(file, file.lastModified());
			}
			Arrays.sort(files, Comparator.<File, Long>comparing(lastModified::get).reversed());

			Map<Long, ConfigProfile> recovered = new LinkedHashMap<>();
			boolean active = false;
			for (File file : files)
			{
				Matcher matcher = PROFILE_FILE_PATTERN.matcher(file.getName());
				if (!matcher.matches())
				{
					continue;
				}

				Long id = Longs.tryParse(matcher.group(2));
				if (id == null || recovered.containsKey(id))
				{
					continue;
				}

				ConfigProfile profile = new ConfigProfile(id);
				profile.setName(matcher.group(1));
				profile.setRev(-1);
				profile.setDefaultForRsProfiles(new ArrayList<>());
				if (!active && !profile.isInternal())
				{
					profile.setActive(true);
					active = true;
				}
				recovered.put(id, profile);
			}

			log.info("Recovered {} profiles from disk", recovered.size());
			modified = true;
			return new ArrayList<>(recovered.values());
		}

		@Override
		@SneakyThrows
		public void close()
		{
			try
			{
				save();
			}
			finally
			{
				release();
			}
		}

		private void release() throws IOException
		{
			try
			{
				lockOut.close();
				lockFile.delete();
			}
			finally
			{
				threadLock.unlock();
			}
		}

		private void save() throws IOException
		{
			if (modified)
			{
				log.debug("saving {} profiles", profiles.size());

				File profilesFile = new File(profilesDir, "profiles.json");
				File tempFile = File.createTempFile("runelite_profiles", null, profilesDir);
				try (FileOutputStream out = new FileOutputStream(tempFile);
					FileChannel channel = out.getChannel();
					OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8))
				{
					Profiles profilesData = new Profiles();
					profilesData.setProfiles(profiles);
					gson.toJson(profilesData, writer);
					writer.flush();
					channel.force(true);
				}

				try
				{
					Files.move(tempFile.toPath(), profilesFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				}
				catch (AtomicMoveNotSupportedException ex)
				{
					log.debug("atomic move not supported", ex);
					Files.move(tempFile.toPath(), profilesFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}

		public List<ConfigProfile> getProfiles()
		{
			return profiles;
		}

		public ConfigProfile createProfile(String name, long id)
		{
			if (findProfile(id) != null)
			{
				throw new IllegalArgumentException("profile " + id + " already exists");
			}

			ConfigProfile profile = new ConfigProfile(id);
			profile.setName(name);
			profile.setSync(false);
			profile.setRev(-1);
			profile.setDefaultForRsProfiles(new ArrayList<>());
			profiles.add(profile);
			modified = true;
			log.debug("Created profile {}", profile);
			return profile;
		}

		public ConfigProfile createProfile(String name)
		{
			return createProfile(name, System.nanoTime());
		}

		public ConfigProfile findProfile(String name)
		{
			return findProfile((profile) -> profile.getName().equals(name));
		}

		public ConfigProfile findProfile(long id)
		{
			return findProfile((profile) -> profile.getId() == id);
		}

		public ConfigProfile findProfile(Predicate<ConfigProfile> condition)
		{
			for (ConfigProfile configProfile: profiles)
			{
				if (condition.test(configProfile))
				{
					return configProfile;
				}
			}
			return null;
		}

		public void removeProfile(long id)
		{
			// keep the properties around on disk as a backup. If this profile is active on another client
			// the profile will be recreated there later with the same id.
			modified |= profiles.removeIf(p -> p.getId() == id);
		}

		public void renameProfile(ConfigProfile profile, String name)
		{
			File oldFile = profileConfigFile(profile);
			File newFile = profileConfigFile(name, profile.getId());

			try
			{
				Path newPath = newFile.toPath();
				if (oldFile.exists())
				{
					Files.move(oldFile.toPath(), newPath, StandardCopyOption.REPLACE_EXISTING);
					log.info("Renamed profile file {} to {}", oldFile.getName(), newFile.getName());
				}
				else
				{
					// no config file is valid if the profile hasn't been used yet.
					log.info("Old profile file {} does not exist", oldFile.getName());
				}
			}
			catch (IOException | InvalidPathException e)
			{
				// keep the old name, as otherwise the profile would lose its config file
				log.error("error renaming profile", e);
				return;
			}

			profile.setName(name);
			modified = true;
		}

		public void dirty()
		{
			modified = true;
		}
	}

	public Lock lock()
	{
		return new Lock();
	}

	public static File profileConfigFile(ConfigProfile profile)
	{
		return profileConfigFile(profile.getName(), profile.getId());
	}

	private static File profileConfigFile(String name, long id)
	{
		return new File(profilesDir, name + "-" + id + ".properties");
	}
}
