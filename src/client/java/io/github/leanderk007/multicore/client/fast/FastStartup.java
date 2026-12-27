/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client.fast;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Half of the time until the menu, one thread reads thousands of classes one after the other. Here others read them ahead of it.
 * They only load them: static initializers still run where and when the game needs them, so their order stays the same.
 */
public final class FastStartup {
	private static final Logger LOGGER = LoggerFactory.getLogger("Multi-Core");
	private static final int MAX_THREADS = 6;
	private static boolean enabled;
	private static boolean skipFade;
	private static @Nullable Thread blockThread;

	private FastStartup() {
	}

	/** Before any mod is initialized, so this reads the settings itself. */
	public static void begin() {
		Properties properties = new Properties();
		Path file = FabricLoader.getInstance().getConfigDir().resolve("multi-core.properties");
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file)) {
				properties.load(reader);
			} catch (IOException | IllegalArgumentException e) {
				LOGGER.warn("Could not read {}", file, e);
			}
		}

		boolean minecraft = properties.getProperty("mode", "auto").trim().equalsIgnoreCase("default");
		enabled = !minecraft && !properties.getProperty("fastStartup", "true").trim().equalsIgnoreCase("false");
		skipFade = !minecraft && properties.getProperty("skipFade", "false").trim().equalsIgnoreCase("true");
		int threads = Math.min(MAX_THREADS, Runtime.getRuntime().availableProcessors() - 1);
		if (enabled) {
			blockThread = Thread.currentThread();
		}

		if (enabled && threads > 0) {
			loadClasses(threads);
		}
	}

	public static boolean isEnabled() {
		return enabled;
	}

	/** Whether this thread is creating the blocks. */
	public static boolean createsBlocks() {
		return blockThread == Thread.currentThread();
	}

	public static void blocksDone() {
		if (blockThread != null) {
			blockThread = null;
			SupportCache.clear();
		}
	}

	public static boolean skipsFade() {
		return skipFade;
	}

	public static void inBackground(final String name, final Runnable task) {
		Thread.ofPlatform().daemon().name("Multi-Core " + name).start(() -> {
			try {
				task.run();
			} catch (Throwable e) {
				LOGGER.warn("Failed in the background: {}", name, e);
			}
		});
	}

	private static void loadClasses(final int threads) {
		ClassLoader loader = FastStartup.class.getClassLoader();
		List<String> names;
		try (InputStream in = loader.getResourceAsStream("multi-core.startup-classes.txt")) {
			if (in == null) {
				return;
			}

			names = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList();
		} catch (IOException e) {
			LOGGER.warn("Could not read the list of classes", e);
			return;
		}

		AtomicInteger next = new AtomicInteger();
		for (int i = 0; i < threads; i++) {
			inBackground("class loader " + i, () -> {
				for (int index = next.getAndIncrement(); index < names.size(); index = next.getAndIncrement()) {
					try {
						Class.forName(names.get(index), false, loader);
					} catch (ClassNotFoundException | LinkageError e) {
						// Not on this system or in this version. If the game needs it, it gets the same error itself.
					}
				}
			});
		}
	}
}