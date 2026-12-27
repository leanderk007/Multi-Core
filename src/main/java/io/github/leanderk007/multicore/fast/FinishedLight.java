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

import net.minecraft.world.level.chunk.DataLayer;
import org.jspecify.annotations.Nullable;

/** Once light is visible, the light engine only changes copies of it. This is not yet so for light that waits in the queue. */
public interface FinishedLight {
	@Nullable DataLayer multicore$finished(long section);
}