/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.fast;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import org.jspecify.annotations.Nullable;

/**
 * Cheaper searches for mobs, items and other entities. They find the same entities in the same order as Minecraft.
 *
 * <p>Minecraft looks at every entity in a section of 16x16x16 blocks for each search, and every mob and item searches
 * several times per tick. So twice as many entities in one place take four times as long.
 */
public final class FastEntities {
	private static volatile boolean enabled;
	private static volatile boolean modelsEnabled;

	/** Whether entities of a class can be solid for others, as boats and shulkers. By default they are not. */
	private static final ClassValue<Boolean> CAN_BE_SOLID = overrides("canBeCollidedWith");
	/** Whether a class has its own rule for what is solid for it, as boats and minecarts. */
	private static final ClassValue<Boolean> OWN_COLLISION_RULE = overrides("canCollideWith");

	private FastEntities() {
	}

	public static boolean isEnabled() {
		return enabled;
	}

	/** Can be changed at any time. */
	public static void setEnabled(final boolean value) {
		enabled = value;
	}

	/** Whether models are drawn faster too. Only the client looks at it. */
	public static boolean areModelsEnabled() {
		return modelsEnabled;
	}

	public static void setModelsEnabled(final boolean value) {
		modelsEnabled = value;
	}

	public static boolean canBeSolid(final Object entity) {
		return CAN_BE_SOLID.get(entity.getClass());
	}

	/** Whether only entities with {@link #canBeSolid} can be solid for this one. */
	public static boolean usesDefaultCollisionRule(final @Nullable Entity entity) {
		return entity == null || !OWN_COLLISION_RULE.get(entity.getClass());
	}

	private static ClassValue<Boolean> overrides(final String method) {
		return new ClassValue<>() {
			@Override
			protected Boolean computeValue(final Class<?> type) {
				try {
					return type.getMethod(method, Entity.class).getDeclaringClass() != Entity.class;
				} catch (NoSuchMethodException | LinkageError e) {
					// Unknown: treat it as an override, which is always correct.
					return true;
				}
			}
		};
	}

	/** Implemented by Entity. */
	public interface Indexed {
		SectionIndex.@Nullable Slot multicore$slot();

		void multicore$setSlot(SectionIndex.@Nullable Slot slot);
	}

	/** Implemented by EntitySection. */
	public interface Section<T extends EntityAccess> {
		/** The entities that can be solid, in the order of the section. Null if there are none. */
		@Nullable List<T> multicore$solids();

		void multicore$countSolidsIn(SolidCount count);
	}

	/** Implemented by EntitySectionStorage. */
	public interface Storage {
		boolean multicore$hasSolids();
	}

	/** How many entities that can be solid a whole dimension has. */
	public static final class SolidCount {
		public int value;
	}
}