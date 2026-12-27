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
import com.sun.jna.platform.win32.BaseTSD.ULONG_PTR;
import com.sun.jna.platform.win32.BaseTSD.ULONG_PTRByReference;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Kernel32Util;
import com.sun.jna.platform.win32.WinNT;
import java.util.ArrayList;
import java.util.List;

/** Limits the whole process (render thread, server thread, garbage collector and all) to some CPU cores. */
final class WindowsAffinity {
	/** The cores the game was started with; 0 until read. */
	private static long original;

	private WindowsAffinity() {
	}

	/** @return whether the process now runs on exactly this many cores */
	static boolean apply(final int cores, final int available) {
		if (!Platform.isWindows()) {
			return false;
		}

		try {
			WinNT.HANDLE process = Kernel32.INSTANCE.GetCurrentProcess();
			if (original == 0) {
				ULONG_PTRByReference processMask = new ULONG_PTRByReference();
				ULONG_PTRByReference systemMask = new ULONG_PTRByReference();
				if (!Kernel32.INSTANCE.GetProcessAffinityMask(process, processMask, systemMask)) {
					return false;
				}

				original = processMask.getValue().longValue();
			}

			// With more than 64 cores Windows splits them into groups that one mask cannot describe.
			if (Long.bitCount(original) != available) {
				return false;
			}

			long mask = cores == available ? original : choose(original, physicalCores(), cores);
			if (Kernel32.INSTANCE.SetProcessAffinityMask(process, new ULONG_PTR(mask))) {
				return true;
			}

			MultiCore.LOGGER.warn("Windows refused the core limit (error {})", Kernel32.INSTANCE.GetLastError());
		} catch (RuntimeException | LinkageError e) {
			MultiCore.LOGGER.warn("Could not limit the CPU cores of the game", e);
		}

		return false;
	}

	private static List<Long> physicalCores() {
		List<Long> cores = new ArrayList<>();
		for (WinNT.SYSTEM_LOGICAL_PROCESSOR_INFORMATION info : Kernel32Util.getLogicalProcessorInformation()) {
			if (info.relationship == WinNT.LOGICAL_PROCESSOR_RELATIONSHIP.RelationProcessorCore) {
				cores.add(info.processorMask.longValue());
			}
		}

		return cores;
	}

	/** Takes one thread of every physical core first, and second threads only once those are used up. */
	static long choose(final long allowed, final List<Long> physicalCores, final int count) {
		long chosen = 0;
		boolean found = true;
		while (found && Long.bitCount(chosen) < count) {
			found = false;
			for (long core : physicalCores) {
				long free = core & allowed & ~chosen;
				if (free != 0 && Long.bitCount(chosen) < count) {
					chosen |= Long.lowestOneBit(free);
					found = true;
				}
			}
		}

		// Cores that Windows did not describe.
		while (Long.bitCount(chosen) < count && (allowed & ~chosen) != 0) {
			chosen |= Long.lowestOneBit(allowed & ~chosen);
		}

		return chosen;
	}
}
