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

/**
 * The classes in this package compute the same terrain as Minecraft, bit for bit, with less work. The game test
 * "exact" compares them with the original code.
 */
public final class FastTerrain {
	private static volatile boolean enabled;

	private FastTerrain() {
	}

	public static boolean isEnabled() {
		return enabled;
	}

	public static void setEnabled(final boolean value) {
		enabled = value;
	}
}
