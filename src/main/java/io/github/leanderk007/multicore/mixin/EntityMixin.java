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

import io.github.leanderk007.multicore.fast.FastEntities;
import io.github.leanderk007.multicore.fast.SectionIndex;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EntityMixin implements FastEntities.Indexed {
	@Unique
	private SectionIndex.@Nullable Slot multicore$slot;

	@Override
	public SectionIndex.@Nullable Slot multicore$slot() {
		return this.multicore$slot;
	}

	@Override
	public void multicore$setSlot(final SectionIndex.@Nullable Slot slot) {
		this.multicore$slot = slot;
	}

	@Inject(method = "setBoundingBox", at = @At("TAIL"))
	private void multicore$moveInIndex(final AABB bb, final CallbackInfo callback) {
		SectionIndex.Slot slot = this.multicore$slot;
		if (slot != null) {
			slot.move(bb);
		}
	}
}