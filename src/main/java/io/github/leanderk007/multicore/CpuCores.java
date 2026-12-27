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

import io.github.leanderk007.multicore.fast.FastEntities;
import io.github.leanderk007.multicore.fast.FastLoading;
import io.github.leanderk007.multicore.fast.FastMemory;
import io.github.leanderk007.multicore.fast.FastTerrain;
import java.util.concurrent.ForkJoinPool;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** Applies the chosen mode and number of cores to the running game. */
public final class CpuCores {
	/** Read once, before any limit is set: on some Java versions a limit also lowers what this reports. */
	private static final int AVAILABLE = Runtime.getRuntime().availableProcessors();
	/** Chunks loaded at once for each core. More hardly helps, and those far away would no longer wait for near ones. */
	private static final int CHUNKS_PER_CORE = 4;
	private static int defaultWorkers;
	private static volatile boolean fastLoading;
	private static volatile int current = AVAILABLE;
	private static @Nullable Thread autoThread;

	private CpuCores() {
	}

	public static int available() {
		return AVAILABLE;
	}

	/** The number of cores in use now. In Auto it changes while the game runs. */
	public static int current() {
		return current;
	}

	/** Which world generation and which code for entities the mode uses. A world that is already open keeps its way of placing features. */
	public static void applyWorldgen(final MultiCoreConfig config) {
		// C2ME already generates chunks in parallel.
		FabricLoader loader = FabricLoader.getInstance();
		boolean ours = config.mode() != CoreMode.DEFAULT && !loader.isModLoaded("c2me");
		ParallelWorldgen.setEnabled(ours && config.parallelWorldgen());
		FastTerrain.setEnabled(ours && config.fastTerrain());
		fastLoading = ours && config.fastLoading();
		updateLoading();
		FastMemory.setEnabled(config.mode() != CoreMode.DEFAULT && config.lessMemory());
		// These mods change the same parts of the game.
		boolean entities = config.mode() != CoreMode.DEFAULT && config.fastEntities();
		FastEntities.setEnabled(entities && !loader.isModLoaded("lithium"));
		FastEntities.setModelsEnabled(entities && !loader.isModLoaded("sodium") && !loader.isModLoaded("iris"));
	}

	/** Can be called at any time, also while chunks are generating. */
	public static synchronized void apply(final MultiCoreConfig config) {
		applyWorldgen(config);
		stopAuto();
		switch (config.mode()) {
			case DEFAULT -> apply(AVAILABLE);
			case MANUAL -> apply(config.cores());
			case AUTO -> startAuto(config.autoMin(), config.autoMax());
		}
	}

	/** A fixed number of cores. */
	public static synchronized void apply(final int requested) {
		stopAuto();
		int cores = Math.clamp(requested, 1, AVAILABLE);
		setWorkers(cores);
		boolean limited = WindowsAffinity.apply(cores, AVAILABLE);
		MultiCore.LOGGER.info(
			"Using {} of {} CPU cores ({} worker threads, {})", cores, AVAILABLE, workers(), limited ? "applies to the whole game" : "applies to worker threads only"
		);
	}

	private static void startAuto(final int min, final int max) {
		// The upper limit is for the whole game. Below it only the number of worker threads changes: Windows itself
		// moves the other threads to free cores.
		apply(max);
		MultiCore.LOGGER.info("Choosing the number of CPU cores automatically, {} to {}", min, max);
		AutoCores auto = new AutoCores(AVAILABLE, min, max);
		SystemLoad load = new SystemLoad(AVAILABLE);
		autoThread = Thread.ofPlatform().daemon().name("Multi-Core Auto").start(() -> {
			try {
				while (true) {
					Thread.sleep(1000);
					int before = auto.current();
					double othersBusy = load.othersBusy();
					int cores = auto.update(othersBusy);
					if (cores != before) {
						synchronized (CpuCores.class) {
							if (Thread.currentThread() != autoThread) {
								return;
							}

							setWorkers(cores);
							MultiCore.LOGGER.debug("Auto: {} CPU cores ({} worker threads), other programs use {}", cores, workers(), othersBusy);
						}
					}
				}
			} catch (InterruptedException e) {
				// Another mode was chosen.
			}
		});
	}

	private static void stopAuto() {
		if (autoThread != null) {
			autoThread.interrupt();
			autoThread = null;
		}
	}

	private static void updateLoading() {
		FastLoading.setLimit(fastLoading ? current * CHUNKS_PER_CORE : 0);
	}

	private static void setWorkers(final int cores) {
		current = cores;
		updateLoading();
		if (Util.backgroundExecutor().service() instanceof ForkJoinPool pool) {
			if (defaultWorkers == 0) {
				defaultWorkers = pool.getParallelism();
			}

			// As Minecraft does: one core stays free for the main thread. With all cores, keep the game's own
			// number, which also respects -Dmax.bg.threads.
			pool.setParallelism(cores == AVAILABLE ? defaultWorkers : Math.clamp(cores - 1, 1, defaultWorkers));
		} else {
			MultiCore.LOGGER.warn("Another mod replaced Minecraft's worker threads; their number stays as it is");
		}
	}

	public static int workers() {
		return Util.backgroundExecutor().service() instanceof ForkJoinPool pool ? pool.getParallelism() : -1;
	}
}