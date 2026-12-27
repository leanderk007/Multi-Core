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

import io.github.leanderk007.multicore.fast.FinishedLight;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LayerLightSectionStorage.class)
abstract class LayerLightSectionStorageMixin<M extends DataLayerStorageMap<M>> implements FinishedLight {
	@Shadow
	protected volatile M visibleSectionData;
	@Shadow
	@Final
	protected Long2ObjectMap<DataLayer> queuedSections;

	@Override
	public @Nullable DataLayer multicore$finished(final long section) {
		return this.queuedSections.containsKey(section) ? null : this.visibleSectionData.getLayer(section);
	}
}