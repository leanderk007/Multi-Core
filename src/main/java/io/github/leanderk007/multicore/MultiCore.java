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

import io.github.leanderk007.multicore.fast.FastMemory;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MultiCore implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("Multi-Core");
	private static MultiCoreConfig config;

	public static MultiCoreConfig config() {
		return config;
	}

	@Override
	public void onInitialize() {
		config = MultiCoreConfig.load();
		CpuCores.applyWorldgen(config);
		if (FabricLoader.getInstance().isModLoaded("c2me")) {
			LOGGER.info("C2ME is installed and already generates chunks in parallel; leaving world generation to it");
		}

		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
			// Once at the start: the options read it only then.
			FastMemory.allowFar(config.mode() != CoreMode.DEFAULT && config.farDistance() && config.lessMemory());
		}

		// The client applies it later, see MultiCoreClient.
		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
			CpuCores.apply(config);
		}
	}
}
