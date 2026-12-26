// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.model;

import java.util.List;

/** A window and the ordered tabs it owns. Geometry and appearance arrive with the windows phase. */
public record WindowConfig(String id, boolean enabled, List<TabConfig> tabs) {
	public WindowConfig {
		tabs = List.copyOf(tabs);
	}
}
