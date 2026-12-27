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

/**
 * Decides how many cores the game should use. Cores that other programs keep busy are left to them: sharing those
 * would slow down both. A lower number is used at once, a higher one only after it was right for a few seconds, so
 * that short pauses of another program do not make the number jump up and down.
 */
public final class AutoCores {
	static final int PATIENCE = 3;
	private final int available;
	private final int min;
	private final int max;
	private int current;
	private int higherFor;
	private int lowestHigher;

	public AutoCores(final int available, final int min, final int max) {
		this.available = available;
		this.max = Math.clamp(max, 1, available);
		this.min = Math.clamp(min, 1, this.max);
		this.current = this.max;
	}

	public int current() {
		return this.current;
	}

	/**
	 * To be called once per second.
	 *
	 * @param othersBusy how many cores other programs used in that second
	 */
	public int update(final double othersBusy) {
		int target = Math.clamp(this.available - Math.round(othersBusy), this.min, this.max);
		if (target <= this.current) {
			this.current = target;
			this.higherFor = 0;
			return this.current;
		}

		this.lowestHigher = this.higherFor == 0 ? target : Math.min(this.lowestHigher, target);
		if (++this.higherFor >= PATIENCE) {
			this.current = this.lowestHigher;
			this.higherFor = 0;
		}

		return this.current;
	}
}