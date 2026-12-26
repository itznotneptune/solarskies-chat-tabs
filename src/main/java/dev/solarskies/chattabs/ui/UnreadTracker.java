// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.ui;

import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ExtendedConfig;
import dev.solarskies.chattabs.core.SessionMirror;
import dev.solarskies.chattabs.core.TabState;
import dev.solarskies.chattabs.core.Unread;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.entity.player.ChatVisiblity;
import org.jetbrains.annotations.Nullable;

/**
 * P4 unread rules that depend on windows. A window is hidden for unread purposes when it's disabled (or
 * unreadable), Chat Visibility is Hidden, or F1 is on with the chat screen closed. A delivery is read iff its tab is the
 * selected tab of a visible window; otherwise the entry is flagged. Each tick, the selected tab of every visible window
 * is cleared, which covers both steady state and a window becoming visible. Search never touches flags (it
 * doesn't exist yet). Tabs that belong to no window are always "hidden".
 */
public final class UnreadTracker {
	private UnreadTracker() {}

	public static void register() {
		Unread.setPolicy(UnreadTracker::readOnDelivery);
	}

	public static boolean visibleForUnread(ExtendedConfig cfg, ExtendedConfig.Window w) {
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled() || !w.drawn()) return false;
		if (mc.options.chatVisibility().get() == ChatVisiblity.HIDDEN) return false;
		return !(mc.gui.hud.isHidden() && !(mc.gui.screen() instanceof ChatScreen));
	}

	static boolean readOnDelivery(String tabId) {
		ExtendedConfig cfg = ConfigManager.get().config();
		ExtendedConfig.Window w = activeWindowOf(cfg, tabId);
		if (w == null) return false;
		ExtendedConfig.Tab shown = w.shownTab();
		return shown != null && tabId.equals(shown.id()) && visibleForUnread(cfg, w);
	}

	/** Client tick: a visible window's selected tab is read. */
	public static void tick() {
		ExtendedConfig cfg = ConfigManager.get().config();
		for (ExtendedConfig.Window w : cfg.windows()) {
			if (!visibleForUnread(cfg, w)) continue;
			ExtendedConfig.Tab shown = w.shownTab();
			if (shown == null || shown.id() == null) continue;
			TabState st = SessionMirror.get().tab(shown.id());
			if (st != null && st.unreadCount() > 0) st.markAllRead();
		}
	}

	private static @Nullable ExtendedConfig.Window activeWindowOf(ExtendedConfig cfg, String tabId) {
		for (ExtendedConfig.Window w : cfg.windows()) {
			if (w.suspended()) continue;
			for (ExtendedConfig.Tab t : w.tabs()) if (tabId.equals(t.id())) return w;
		}
		return null;
	}
}
