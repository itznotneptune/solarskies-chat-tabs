// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.mixin;

import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Approved P1 accessor: the open suggestion list, or null when none is shown. */
@Mixin(CommandSuggestions.class)
public interface CommandSuggestionsAccessor {
	@Accessor("suggestions")
	CommandSuggestions.SuggestionsList solarchattabs$suggestions();
}
