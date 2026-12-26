// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.core;

import dev.solarskies.chattabs.compat.ChatPatchesAdapter;
import dev.solarskies.chattabs.filter.MatchText;
import dev.solarskies.chattabs.filter.RestoredText;
import dev.solarskies.chattabs.model.RoutingConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Headless routing with the P9 runtime filter guard. Every tab is evaluated before the one decision is
 * returned; a tab whose matcher throws is runtime-suspended and treated as not matching. Nothing propagates out.
 */
public final class Router {
	private static final Router INSTANCE = new Router();

	private volatile RoutingConfig config = RoutingConfig.EMPTY;

	private Router() {}

	public static Router get() {
		return INSTANCE;
	}

	public RoutingConfig config() {
		return config;
	}

	/** Replaces the routing snapshot; messages already delivered are unaffected. */
	public void install(RoutingConfig newConfig) {
		config = newConfig;
		Diagnostics.event("config_installed", "tabs", newConfig.tabs().size(), "configSuspended", newConfig.configErrorSummary().keySet().toString());
	}

	/**
	 * The §4.6 conditions beyond "a healthy hiding destination": global switch on; adapter not degraded and the hidden
	 * cap readable (P7, else degraded); not AMBIGUOUS (unknown origin or unrecognized restored structure, Q16b); and
	 * Chat Patches didn't condense a visible duplicate during this call. Boundary lines never reach here.
	 */
	private static boolean hideAllowed(RoutingConfig cfg, CaptureFrame f, boolean ambiguous, ChatPatchesAdapter adapter) {
		if (!cfg.hidingEnabled() || ambiguous || adapter.isDegraded()) return false;
		if (adapter.chatMaxMessages().isEmpty()) return false; // unreadable cap: the adapter entered degraded mode
		if (Capture.condensationDetected(f)) return false;
		return true;
	}

	RoutingDecision decide(CaptureFrame f) {
		RoutingConfig cfg = config; // one snapshot per message
		if (cfg.tabs().isEmpty()) return RoutingDecision.NONE;

		// Chat Patches' boundary line is exempt and always stays in the main chat. Chat Patches recognizes it by the
		// insertion on sibling 1 of its processed structure, so a live boundary line (whose original lacks that structure)
		// is checked on the processed main-chat content too; a restored one carries it already.
		ChatPatchesAdapter adapter = ChatPatchesAdapter.get();
		if (Boolean.TRUE.equals(adapter.isBoundaryLine(f.original))
				|| f.message != null && Boolean.TRUE.equals(adapter.isBoundaryLine(f.message.content()))) return RoutingDecision.EXEMPT;

		// Restored history: the P2 structural reconstruction gives the matching text; an unrecognized
		// structure is AMBIGUOUS (routed best-effort, never hidden, Q16b). Only tabs with restoreHistory receive it.
		boolean restored = f.origin == Origin.RESTORED;
		boolean ambiguous = f.origin == Origin.UNKNOWN;
		String matchText;
		if (restored) {
			RestoredText.Result rt = RestoredText.reconstruct(f.original);
			matchText = rt.matchText();
			ambiguous = rt.ambiguous();
			f.reconstructionNote = rt.ambiguous() ? rt.reason() : null;
		} else {
			matchText = f.original.getString();
		}
		f.matchText = matchText;

		// Exact matching text, no normalization; prepared once and shared by every tab.
		MatchText text = MatchText.reusable(matchText);
		List<TabState> deliver = new ArrayList<>();
		boolean wouldHide = false;
		SessionMirror mirror = SessionMirror.get();
		for (RoutingConfig.CompiledTab tab : cfg.tabs()) {
			if (tab.suspended()) continue; // invalid filters are never executed
			if (restored && !tab.config().restoreHistory()) continue; // per-tab restored history
			TabState state = mirror.state(tab.id());
			if (state.isRuntimeSuspended()) continue;
			boolean match;
			try {
				match = tab.matches(text);
			} catch (RuntimeException e) {
				match = false;
				state.suspend(e.getClass().getName());
				Warnings.report("tab:" + tab.id() + ":matcher:" + e.getClass().getName(), Warnings.Toast.TAB_SUSPENDED,
						"Tab '" + tab.id() + "' filter evaluation failed; tab suspended until relaunch", e, tab.config().name());
				Diagnostics.event("tab_suspended", "tab", tab.id(), "exception", e.getClass().getName());
			}
			if (match) {
				deliver.add(state);
				if (!wouldHide && tab.config().hideFromMainChat() && tab.config().enabled() && cfg.windowEnabled(tab.windowId()) && !state.isRuntimeSuspended()) {
					wouldHide = true; // a healthy, enabled hiding tab in an enabled window that actually receives it
				}
			}
		}
		boolean hidden = wouldHide && hideAllowed(cfg, f, ambiguous, adapter);
		return new RoutingDecision(List.copyOf(deliver), hidden, ambiguous, false);
	}
}
