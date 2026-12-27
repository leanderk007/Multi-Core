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

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.leanderk007.multicore.fast.FastEntities;
import java.nio.ByteOrder;
import net.minecraft.util.ARGB;

/** Draws the models of mobs, chests and so on faster, with exactly the same vertices. */
public final class FastModels {
	private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
	private FastModels() {
	}

	public static boolean isEnabled() {
		return LITTLE_ENDIAN && FastEntities.areModelsEnabled();
	}

	public static void write(final Buffer buffer, final CubeMesh mesh, final PoseStack.Pose pose, final int light, final int overlay, final int color) {
		int vertices = mesh.vertices();
		if (vertices != 0) {
			mesh.write(buffer.multicore$addVertices(vertices), pose, ARGB.toABGR(color), overlay, light, buffer.multicore$scratch());
		}
	}

	/** A BufferBuilder. */
	public interface Buffer {
		/** Whether whole cubes can be written to it: it has the format of entities and is made of quads. */
		boolean multicore$takesCubes();

		/** Adds this many vertices, which the caller has to write completely, and returns where the first one goes. */
		long multicore$addVertices(int count);

		CubeMesh.Scratch multicore$scratch();
	}
}
