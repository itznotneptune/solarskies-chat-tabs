// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

/** Vanilla's Yes/No dialog on a Solar panel. */
final class SolarConfirm extends ConfirmScreen {
	SolarConfirm(BooleanConsumer callback, Component title, Component message) {
		super(callback, title, message);
	}

	@Override
	protected void addButtons(LinearLayout row) {
		yesButton = row.addChild(new SolarButton(yesButtonComponent, 100, b -> callback.accept(true)).primary());
		noButton = row.addChild(new SolarButton(noButtonComponent, 100, b -> callback.accept(false)));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractBackground(g, mx, my, delta);
		int x = layout.getX() - 14, y = layout.getY() - 12, right = layout.getX() + layout.getWidth() + 14, bottom = layout.getY() + layout.getHeight() + 12;
		Draw.panel(g, x, y, right, bottom, Draw.PANEL, Draw.BORDER);
		g.fill(x + 1, y, right - 1, y + 1, Draw.ACCENT);
	}
}
