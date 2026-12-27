/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client;

import io.github.leanderk007.multicore.CpuCores;
import io.github.leanderk007.multicore.MultiCore;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;

public final class MultiCoreClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// Not earlier: Minecraft sizes its chunk mesh buffers by the core count while it starts, and those
		// must be enough for when the slider is raised again.
		ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> CpuCores.apply(MultiCore.config()));
	}
}
