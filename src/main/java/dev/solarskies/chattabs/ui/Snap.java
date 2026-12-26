// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.ui;

import java.util.List;

/** Pulls the edges of a window being moved or resized onto nearby edges. Rectangles are {left, top, width, height}. */
final class Snap {
	/** How close (GUI pixels) an edge must be. */
	static final int DISTANCE = 6;

	private Snap() {}

	/** Moving snaps any edge and keeps the size; resizing snaps the right and bottom edges only. */
	static int[] apply(int[] r, boolean resize, List<int[]> targets) {
		int[] out = r.clone();
		out[resize ? 2 : 0] += offset(r, 0, resize, targets);
		out[resize ? 3 : 1] += offset(r, 1, resize, targets);
		return out;
	}

	/** Distance to the nearest edge along {@code axis} (0 = x, 1 = y), among targets beside or touching the window. */
	private static int offset(int[] r, int axis, boolean resize, List<int[]> targets) {
		int across = 1 - axis, start = r[axis], end = start + r[axis + 2], best = DISTANCE + 1;
		for (int[] t : targets) {
			if (r[across] > t[across] + t[across + 2] + DISTANCE || t[across] > r[across] + r[across + 2] + DISTANCE) continue;
			for (int edge : new int[]{t[axis], t[axis] + t[axis + 2]}) {
				if (!resize && Math.abs(edge - start) < Math.abs(best)) best = edge - start;
				if (Math.abs(edge - end) < Math.abs(best)) best = edge - end;
			}
		}
		return Math.abs(best) > DISTANCE ? 0 : best;
	}
}
