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

/** How many chunks around the players are loaded or generated at the same time. */
public final class FastLoading {
	private static volatile int limit;

	private FastLoading() {
	}

	/** 0 for Minecraft's own limit. Can be changed at any time. */
	public static void setLimit(final int value) {
		limit = value;
	}

	public static int limit(final int original) {
		return Math.max(original, limit);
	}
}