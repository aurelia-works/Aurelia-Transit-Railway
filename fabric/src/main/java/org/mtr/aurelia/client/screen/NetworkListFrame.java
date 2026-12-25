package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;

import javax.annotation.Nullable;

/** A tool that changes the railway: a player who may not is told so, instead of only finding everything grey. */
abstract class NetworkListFrame<T> extends AureliaListFrame<T> {

	NetworkListFrame(Text title, @Nullable Screen parent) {
		super(title, parent);
	}

	@Override
	protected Text hint() {
		final Text said = super.hint();
		return said.getString().isEmpty() && !MtrBridge.canEdit() ? Text.translatable("gui.aurelia.kit.read_only") : said;
	}

	/** "Platform 6 (1 of 9)": the platform in use, and how many the station has. */
	static String ofPlatforms(String platform, int index, int count) {
		return count < 2 ? platform : platform + " " + Text.translatable("gui.aurelia.control.of", index, count).getString();
	}
}
