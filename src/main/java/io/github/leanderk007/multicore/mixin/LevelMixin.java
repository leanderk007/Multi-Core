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

import com.google.common.collect.ImmutableList;
import io.github.leanderk007.multicore.fast.FastEntities;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.util.Continuation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
abstract class LevelMixin implements LevelAccessor {
	@Shadow
	protected abstract LevelEntityGetter<Entity> getEntities();

	@Shadow
	public abstract Collection<EnderDragonPart> dragonParts();

	/** As EntityGetter.getEntityCollisions, but looks only at entities that can be solid if possible. */
	@Override
	public List<VoxelShape> getEntityCollisions(final @Nullable Entity source, final AABB testArea) {
		if (testArea.getSize() < 1.0E-7) {
			return List.of();
		}

		AABB area = testArea.inflate(1.0E-7);
		List<Entity> colliding;
		if (FastEntities.isEnabled() && FastEntities.usesDefaultCollisionRule(source)
			&& this.getEntities() instanceof LevelEntityGetterAdapter<Entity> adapter) {
			colliding = this.multicore$findSolids(adapter.sectionStorage, source, area);
		} else {
			colliding = this.getEntities(source, area, multicore$canCollide(source));
		}

		if (colliding.isEmpty()) {
			return List.of();
		}

		ImmutableList.Builder<VoxelShape> shapes = ImmutableList.builderWithExpectedSize(colliding.size());
		for (Entity entity : colliding) {
			shapes.add(Shapes.create(entity.getBoundingBox()));
		}

		return shapes.build();
	}

	@Unique
	private static Predicate<Entity> multicore$canCollide(final @Nullable Entity source) {
		return source == null ? EntitySelector.CAN_BE_COLLIDED_WITH : EntitySelector.NO_SPECTATORS.and(source::canCollideWith);
	}

	@Unique
	private List<Entity> multicore$findSolids(final EntitySectionStorage<Entity> storage, final @Nullable Entity source, final AABB area) {
		boolean anySolids = ((FastEntities.Storage)storage).multicore$hasSolids();
		Collection<EnderDragonPart> parts = this.dragonParts();
		if (!anySolids && parts.isEmpty()) {
			return List.of();
		}

		Predicate<Entity> canCollide = multicore$canCollide(source);
		List<Entity> output = new ArrayList<>();
		if (anySolids) {
			storage.forEachAccessibleNonEmptySection(area, section -> {
				@SuppressWarnings("unchecked")
				List<Entity> solids = ((FastEntities.Section<Entity>)(Object)section).multicore$solids();
				if (solids != null) {
					for (Entity entity : solids) {
						if (entity.getBoundingBox().intersects(area) && entity != source && canCollide.test(entity)) {
							output.add(entity);
						}
					}
				}

				return Continuation.CONTINUE;
			});
		}

		for (EnderDragonPart part : parts) {
			if (FastEntities.canBeSolid(part) && part != source && part.parentMob != source && canCollide.test(part) && area.intersects(part.getBoundingBox())) {
				output.add(part);
			}
		}

		return output;
	}
}