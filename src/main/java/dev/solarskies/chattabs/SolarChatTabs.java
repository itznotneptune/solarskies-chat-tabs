// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs;

import dev.solarskies.chattabs.compat.ChatPatchesAdapter;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.core.Capture;
import dev.solarskies.chattabs.core.OrphanRestore;
import dev.solarskies.chattabs.core.Diagnostics;
import dev.solarskies.chattabs.dev.DevHooks;
import dev.solarskies.chattabs.gui.Keybinds;
import dev.solarskies.chattabs.render.WindowRenderer;
import dev.solarskies.chattabs.ui.ChatScreenInput;
import dev.solarskies.chattabs.ui.UnreadTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entrypoint. Phase 4: adds the configuration GUI, keybind, optional Mod Menu entry and tab relocation. */
public final class SolarChatTabs implements ClientModInitializer {
	public static final String MOD_ID = "solarchattabs";
	public static final Logger LOGGER = LoggerFactory.getLogger("SolarSkies Chat Tabs");

	@Override
	public void onInitializeClient() {
		if (DevHooks.disabled()) {
			LOGGER.warn("Dev kill switch set (solarchattabs.dev.disable): mod inactive, no mixins applied");
			return;
		}
		// Chat Patches loads its config in its own initializer; the self-check runs once every mod has initialized.
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			ChatPatchesAdapter.get().selfCheck();
			ConfigManager.get().startup(); // config/solarskies-chat-tabs.json: the routing configuration
			Updater.start(ConfigManager.get().config().autoUpdate());
			Diagnostics.event("startup", "degraded", ChatPatchesAdapter.get().isDegraded());
		});
		// Liveness pruning also runs on a tick check, never inside screen input handlers.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Capture.onTick(client.gui.hud.getChat());
			UnreadTracker.tick();
			ConfigManager.get().tick();
			Updater.tick(ConfigManager.get().config().autoUpdate());
			OrphanRestore.tick(client);
			Keybinds.tick(client);
		});
		Keybinds.register(); // P15: unbound by default
		UnreadTracker.register();
		WindowRenderer.register(); // gameplay path
		ChatScreenInput.register(); // chat-open path and P11 input
	}
}
