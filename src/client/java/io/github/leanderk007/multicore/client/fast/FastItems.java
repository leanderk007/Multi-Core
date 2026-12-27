/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client.fast;

import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Draws many items with few draw calls. Minecraft means to do that itself: before it starts a new draw call it looks for
 * one with the same state. But it never finds one, because {@link ScissorState} has no {@code equals}. So with items from
 * two textures, as swords and blocks, there is a new draw call at almost every item, and a longer search for each of them.
 *
 * <p>Only used by the render thread.
 */
public final class FastItems {
	/** Whether two prepared render types can never be equal, so that searching for one is a waste of time. */
	private static final boolean NEVER_EQUAL = !overridesEquals();
	private static final Matrix4f LAST_POSE = new Matrix4f();
	private static int unit;
	private static int lastUnit;

	private FastItems() {
	}

	private static boolean overridesEquals() {
		try {
			return ScissorState.class.getMethod("equals", Object.class).getDeclaringClass() != Object.class;
		} catch (NoSuchMethodException e) {
			return true;
		}
	}

	public static boolean isSearchUseless() {
		return NEVER_EQUAL && FastModels.isEnabled();
	}

	public static void begin() {
		unit = ++lastUnit;
		LAST_POSE.zero();
	}

	/** Layers of the same item can lie exactly on each other, so they count as one item, whose order is kept. */
	public static void nextItem(final Matrix4fc pose) {
		if (unit != 0 && !LAST_POSE.equals(pose)) {
			LAST_POSE.set(pose);
			lastUnit = lastUnit == Integer.MAX_VALUE ? 1 : lastUnit + 1;
			unit = lastUnit;
		}
	}

	public static void end() {
		unit = 0;
	}

	/** A number for the item that is being drawn, or 0 if it isn't an item. */
	public static int unit() {
		return unit;
	}

	/** Whether the depth decides what is visible, and not the order. */
	public static boolean canMerge(final RenderType type) {
		return !type.hasBlending() && type.canConsolidateConsecutiveGeometry() && DepthStencilState.DEFAULT.equals(type.pipeline().getDepthStencilState());
	}
}