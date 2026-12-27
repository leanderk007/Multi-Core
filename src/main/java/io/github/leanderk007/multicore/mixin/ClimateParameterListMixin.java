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

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.leanderk007.multicore.fast.FastBiomeSearch;
import io.github.leanderk007.multicore.fast.FastTerrain;
import net.minecraft.world.level.biome.Climate;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Climate.ParameterList.class)
abstract class ClimateParameterListMixin<T> {
	@Shadow
	@Final
	private Climate.RTree<T> index;
	@Unique
	private volatile @Nullable FastBiomeSearch<T> multicore$search;

	@WrapMethod(method = "findValueIndex(Lnet/minecraft/world/level/biome/Climate$TargetPoint;)Ljava/lang/Object;")
	private T multicore$fastSearch(final Climate.TargetPoint target, final Operation<T> original) {
		if (!FastTerrain.isEnabled()) {
			return original.call(target);
		}

		FastBiomeSearch<T> search = this.multicore$search;
		if (search == null) {
			search = new FastBiomeSearch<>(this.index);
			this.multicore$search = search;
		}

		return search.find(target);
	}
}