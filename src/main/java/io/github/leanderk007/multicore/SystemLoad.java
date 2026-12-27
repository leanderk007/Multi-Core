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

import com.sun.jna.Platform;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;

/** Measures how many cores other programs keep busy. */
final class SystemLoad {
	private final OperatingSystemMXBean os = (OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
	private final int available;
	private long lastNanos;
	private long lastProcess;
	private long lastIdle;
	private long lastTotal;

	SystemLoad(final int available) {
		this.available = available;
		this.othersBusy();
	}

	/** Since the last call. 0 if the system does not tell. */
	double othersBusy() {
		long nanos = System.nanoTime();
		long process = this.os.getProcessCpuTime();
		double own = (double)(process - this.lastProcess) / Math.max(1, nanos - this.lastNanos);
		this.lastNanos = nanos;
		this.lastProcess = process;
		double system = this.systemLoad();
		return system < 0 ? 0 : Math.max(0, system * this.available - own);
	}

	/** 0 to 1, negative if unknown. */
	private double systemLoad() {
		if (!Platform.isWindows()) {
			return this.os.getCpuLoad();
		}

		// Java's own value comes from the performance counters, which are broken on some PCs.
		WinBase.FILETIME idle = new WinBase.FILETIME();
		WinBase.FILETIME kernel = new WinBase.FILETIME();
		WinBase.FILETIME user = new WinBase.FILETIME();
		if (!Kernel32.INSTANCE.GetSystemTimes(idle, kernel, user)) {
			return -1;
		}

		long idleTime = idle.toDWordLong().longValue();
		// The kernel time includes the idle time.
		long totalTime = kernel.toDWordLong().longValue() + user.toDWordLong().longValue();
		long idleDelta = idleTime - this.lastIdle;
		long totalDelta = totalTime - this.lastTotal;
		this.lastIdle = idleTime;
		this.lastTotal = totalTime;
		return totalDelta <= 0 ? -1 : 1 - (double)idleDelta / totalDelta;
	}
}