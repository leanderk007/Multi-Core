/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore;

import java.util.Locale;

public enum CoreMode {
	/** Multi-Core chooses the number of cores while the game runs, see {@link AutoCores}. */
	AUTO,
	/** A fixed number of cores. */
	MANUAL,
	/** As Minecraft without this mod. */
	DEFAULT;

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}
}