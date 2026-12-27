/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.mixin;

import io.github.leanderk007.multicore.AreaScheduler;
import io.github.leanderk007.multicore.ParallelWorldgen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin implements ParallelWorldgen.Holder {
	@Unique
	private final @Nullable AreaScheduler multicore$areaScheduler = ParallelWorldgen.isEnabled()
		? new AreaScheduler(Util.backgroundExecutor().forName("multicoreWorldgen"))
		: null;

	@Override
	public @Nullable AreaScheduler multicore$areaScheduler() {
		return this.multicore$areaScheduler;
	}
}
