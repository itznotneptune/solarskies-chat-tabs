// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.model;

import dev.solarskies.chattabs.filter.FilterSpec;

import java.util.List;

/** A tab as configured (schema §7.2). {@code hideFromMainChat} takes effect per the visibility rules. */
public record TabConfig(String id, String name, boolean enabled, boolean hideFromMainChat, boolean restoreHistory,
		boolean matchAll, List<FilterSpec> include, List<FilterSpec> exclude) {
	public TabConfig {
		include = List.copyOf(include);
		exclude = List.copyOf(exclude);
	}
}
