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

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.world.level.levelgen.heightproviders.UniformHeight;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shared by all chunks; the set of already logged warnings is not thread-safe. */
@Mixin(UniformHeight.class)
abstract class UniformHeightMixin {
	@Shadow
	@Final
	@Mutable
	private LongSet warnedFor;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void multicore$synchronizedWarnings(final CallbackInfo ci) {
		this.warnedFor = LongSets.synchronize(this.warnedFor);
	}
}
