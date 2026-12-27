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
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntitySectionStorage.class)
abstract class EntitySectionStorageMixin<T extends EntityAccess> implements FastEntities.Storage {
	/** Up to this many sections it is faster to look for each one than to go through the sorted set. */
	@Unique
	private static final int multicore$MAX_SECTIONS = 27;
	@Shadow
	@Final
	private Long2ObjectMap<EntitySection<T>> sections;
	@Unique
	private final FastEntities.SolidCount multicore$solidCount = new FastEntities.SolidCount();

	@Override
	public boolean multicore$hasSolids() {
		return this.multicore$solidCount.value > 0;
	}

	@SuppressWarnings("unchecked")
	@Inject(method = "createSection", at = @At("RETURN"))
	private void multicore$countSolids(final long sectionPos, final CallbackInfoReturnable<EntitySection<T>> callback) {
		((FastEntities.Section<T>)callback.getReturnValue()).multicore$countSolidsIn(this.multicore$solidCount);
	}

	@Inject(method = "forEachAccessibleNonEmptySection", at = @At("HEAD"), cancellable = true)
	private void multicore$lookUpSections(final AABB bb, final AbortableIterationConsumer<EntitySection<T>> output, final CallbackInfo callback) {
		if (!FastEntities.isEnabled()) {
			return;
		}

		int xMin = SectionPos.posToSectionCoord(bb.minX - 2.0);
		int yMin = SectionPos.posToSectionCoord(bb.minY - 4.0);
		int zMin = SectionPos.posToSectionCoord(bb.minZ - 2.0);
		int xMax = SectionPos.posToSectionCoord(bb.maxX + 2.0);
		int yMax = SectionPos.posToSectionCoord(bb.maxY + 0.0);
		int zMax = SectionPos.posToSectionCoord(bb.maxZ + 2.0);
		// As long: a huge box must not overflow. Coordinates that do not fit into a section key are left to Minecraft too.
		long sizeX = (long)xMax - xMin + 1;
		long sizeY = (long)yMax - yMin + 1;
		long sizeZ = (long)zMax - zMin + 1;
		if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
			callback.cancel();
			return;
		}

		if (sizeX > multicore$MAX_SECTIONS || sizeY > multicore$MAX_SECTIONS || sizeZ > multicore$MAX_SECTIONS || sizeX * sizeY * sizeZ > multicore$MAX_SECTIONS
			|| xMin < -(1 << 21) || xMax >= 1 << 21 || zMin < -(1 << 21) || zMax >= 1 << 21 || yMin < -(1 << 19) || yMax >= 1 << 19) {
			return;
		}

		callback.cancel();
		// The order of the sorted set: in a section key, negative z and y come after the positive ones.
		int zFirst = zMin < 0 && zMax >= 0 ? 0 : zMin;
		int yFirst = yMin < 0 && yMax >= 0 ? 0 : yMin;
		for (int x = xMin; x <= xMax; x++) {
			int z = zFirst;
			for (int i = 0; i < sizeZ; i++) {
				int y = yFirst;
				for (int j = 0; j < sizeY; j++) {
					EntitySection<T> section = this.sections.get(SectionPos.asLong(x, y, z));
					if (section != null && !section.isEmpty() && section.getStatus().isAccessible() && output.accept(section).shouldAbort()) {
						return;
					}

					y = y == yMax ? yMin : y + 1;
				}

				z = z == zMax ? zMin : z + 1;
			}
		}
	}
}