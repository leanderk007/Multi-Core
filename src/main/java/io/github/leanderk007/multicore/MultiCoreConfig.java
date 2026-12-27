/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/** config/multi-core.properties */
public final class MultiCoreConfig {
	private static final String ALL = "all";
	private final Path file;
	private CoreMode mode = CoreMode.AUTO;
	private int cores = CpuCores.available();
	private int autoMin = Math.min(2, CpuCores.available());
	private int autoMax = CpuCores.available();
	private boolean parallelWorldgen = true;
	private boolean fastTerrain = true;
	private boolean fastEntities = true;
	private boolean fastLoading = true;
	private boolean fastStartup = true;
	private boolean lessMemory = true;
	private boolean farDistance = true;
	private boolean skipFade;

	private MultiCoreConfig(final Path file) {
		this.file = file;
	}

	static MultiCoreConfig load() {
		MultiCoreConfig config = new MultiCoreConfig(FabricLoader.getInstance().getConfigDir().resolve("multi-core.properties"));
		if (Files.exists(config.file)) {
			Properties properties = new Properties();
			try (Reader reader = Files.newBufferedReader(config.file)) {
				properties.load(reader);
				config.cores = cores(properties.getProperty("cores", ALL));
				config.autoMax = cores(properties.getProperty("autoMax", ALL));
				config.autoMin = Math.min(cores(properties.getProperty("autoMin", Integer.toString(config.autoMin))), config.autoMax);
				config.parallelWorldgen = !properties.getProperty("parallelWorldgen", "true").trim().equalsIgnoreCase("false");
				config.fastTerrain = !properties.getProperty("fastTerrain", "true").trim().equalsIgnoreCase("false");
				config.fastEntities = !properties.getProperty("fastEntities", "true").trim().equalsIgnoreCase("false");
				config.fastLoading = !properties.getProperty("fastLoading", "true").trim().equalsIgnoreCase("false");
				config.fastStartup = !properties.getProperty("fastStartup", "true").trim().equalsIgnoreCase("false");
				config.lessMemory = !properties.getProperty("lessMemory", "true").trim().equalsIgnoreCase("false");
				config.farDistance = !properties.getProperty("farDistance", "true").trim().equalsIgnoreCase("false");
				config.skipFade = properties.getProperty("skipFade", "false").trim().equalsIgnoreCase("true");
				String mode = properties.getProperty("mode");
				// Files from before the modes: a chosen number of cores stays.
				config.mode = mode != null
					? CoreMode.valueOf(mode.trim().toUpperCase(Locale.ROOT))
					: config.cores < CpuCores.available() ? CoreMode.MANUAL : CoreMode.AUTO;
			} catch (IOException | IllegalArgumentException e) {
				MultiCore.LOGGER.warn("Could not read all of {}; using defaults for the rest", config.file, e);
			}
		} else {
			config.save();
		}

		return config;
	}

	private static int cores(final @Nullable String value) {
		return value == null || value.trim().equalsIgnoreCase(ALL) ? CpuCores.available() : Math.clamp(Integer.parseInt(value.trim()), 1, CpuCores.available());
	}

	public CoreMode mode() {
		return this.mode;
	}

	/** For {@link CoreMode#MANUAL}. */
	public int cores() {
		return this.cores;
	}

	/** Lower limit for {@link CoreMode#AUTO}. */
	public int autoMin() {
		return this.autoMin;
	}

	/** Upper limit for {@link CoreMode#AUTO}. */
	public int autoMax() {
		return this.autoMax;
	}

	public boolean parallelWorldgen() {
		return this.parallelWorldgen;
	}

	public boolean fastTerrain() {
		return this.fastTerrain;
	}

	public boolean fastEntities() {
		return this.fastEntities;
	}

	public boolean lessMemory() {
		return this.lessMemory;
	}

	public boolean farDistance() {
		return this.farDistance;
	}

	public boolean fastLoading() {
		return this.fastLoading;
	}

	public void setMode(final CoreMode mode) {
		this.mode = mode;
		this.save();
	}

	public void setCores(final int cores) {
		this.cores = cores;
		this.save();
	}

	/** Moves the upper limit along if it would be below. */
	public void setAutoMin(final int autoMin) {
		this.autoMin = autoMin;
		this.autoMax = Math.max(this.autoMax, autoMin);
		this.save();
	}

	/** Moves the lower limit along if it would be above. */
	public void setAutoMax(final int autoMax) {
		this.autoMax = autoMax;
		this.autoMin = Math.min(this.autoMin, autoMax);
		this.save();
	}

	private void save() {
		Properties properties = new Properties();
		properties.setProperty("mode", this.mode.id());
		properties.setProperty("cores", text(this.cores));
		properties.setProperty("autoMin", Integer.toString(this.autoMin));
		properties.setProperty("autoMax", text(this.autoMax));
		properties.setProperty("parallelWorldgen", Boolean.toString(this.parallelWorldgen));
		properties.setProperty("fastTerrain", Boolean.toString(this.fastTerrain));
		properties.setProperty("fastLoading", Boolean.toString(this.fastLoading));
		properties.setProperty("fastStartup", Boolean.toString(this.fastStartup));
		properties.setProperty("lessMemory", Boolean.toString(this.lessMemory));
		properties.setProperty("farDistance", Boolean.toString(this.farDistance));
		properties.setProperty("skipFade", Boolean.toString(this.skipFade));
		properties.setProperty("fastEntities", Boolean.toString(this.fastEntities));
		try {
			Files.createDirectories(this.file.getParent());
			try (Writer writer = Files.newBufferedWriter(this.file)) {
				properties.store(
					writer,
					"Multi-Core. mode: auto, manual or default (as Minecraft without this mod). cores: for manual. autoMin, autoMax: limits for auto."
						+ " Numbers of cores: 1 to the number of logical cores, or all."
						+ " parallelWorldgen, fastTerrain: set to false if another world generation mod misbehaves."
						+ " fastLoading: the same for loading more chunks at once. fastEntities: the same for mobs and items."
						+ " lessMemory: the same for sharing chunks between server and client. farDistance: allows a render distance of 48."
						+ " fastStartup: the same for starting the game. skipFade: true to skip the two seconds in which the logo fades out."
				);
			}
		} catch (IOException e) {
			MultiCore.LOGGER.warn("Could not save {}", this.file, e);
		}
	}

	/** "all" and not the number, so that the setting still fits after a CPU upgrade. */
	private static String text(final int cores) {
		return cores >= CpuCores.available() ? ALL : Integer.toString(cores);
	}
}