package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mod.Keys;
import org.mtr.mod.Patreon;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MTR's own settings, with the way into the Aurelia panel and MTR's supporters. Saves like MTR's screen, when it closes. */
public final class MtrOptionsScreen extends AureliaFrame {

	private final Client settings = Config.getClient();
	private int resolution = settings.getDynamicTextureResolution();
	private int sway = (int) (settings.getVehicleOscillationMultiplier() * 10);

	public MtrOptionsScreen(@Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.options.title"), parent);
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_SETTINGS;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.edit.options.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		rows.add(Option.action("gui.aurelia.edit.options.open", () -> client.setScreen(new AureliaPanelScreen(this))).primary().detail("gui.aurelia.edit.options.panel"));
		rows.add(Option.heading("gui.aurelia.edit.options.announcements"));
		rows.add(Option.toggle("gui.aurelia.edit.options.chat", settings::getChatAnnouncements, settings::toggleChatAnnouncements).help("gui.aurelia.edit.options.chat.help"));
		rows.add(Option.toggle("gui.aurelia.edit.options.tts", settings::getTextToSpeechAnnouncements, settings::toggleTextToSpeechAnnouncements).help("gui.aurelia.edit.options.tts.help"));
		rows.add(Option.heading("gui.aurelia.edit.options.looks"));
		rows.add(Option.choice(() -> Text.translatable("gui.aurelia.edit.options.language", settings.getLanguageDisplay().translationKey.getString()), settings::cycleLanguageDisplay)
				.help("gui.aurelia.edit.options.language.help"));
		rows.add(Option.toggle("gui.aurelia.edit.options.font", settings::getUseMTRFont, settings::toggleUseMTRFont));
		rows.add(Option.slider(0, Client.DYNAMIC_RESOLUTION_COUNT - 1, 1, () -> resolution, value -> resolution = (int) value,
				value -> Text.translatable("gui.aurelia.edit.options.resolution", (int) value)).help("gui.aurelia.edit.options.resolution.help"));
		rows.add(Option.slider(0, Client.TRAIN_OSCILLATION_COUNT, 1, () -> sway, value -> sway = (int) value,
				value -> Text.translatable("gui.aurelia.edit.options.sway", (int) value * 10)).help("gui.aurelia.edit.options.sway.help"));
		rows.add(Option.heading("gui.aurelia.edit.options.speed"));
		rows.add(Option.toggle("gui.aurelia.edit.options.translucent", settings::getHideTranslucentParts, settings::toggleHideTranslucentParts).help("gui.aurelia.edit.options.translucent.help"));
		rows.add(Option.toggle("gui.aurelia.edit.options.rail3d", settings::getDefaultRail3D, settings::toggleDefaultRail3D).enabled(OptimizedRenderer::hasOptimizedRendering));
		rows.add(Option.toggle("gui.aurelia.edit.options.shadows", settings::getDisableShadowsForShaders, settings::toggleDisableShadowsForShaders));
		rows.add(Option.heading("gui.aurelia.edit.options.about"));
		rows.add(Option.action("gui.mtr.support", () -> Util.getOperatingSystem().open("https://www.patreon.com/minecraft_transit_railway")));
		rows.add(Option.readout("gui.aurelia.edit.options.version", () -> Text.literal(Keys.MOD_VERSION)));
		supporters(rows);
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	/** MTR's supporters, tier by tier. */
	private static void supporters(List<Option> rows) {
		final Map<String, List<String>> tiers = new LinkedHashMap<>();
		final Map<String, Integer> colours = new LinkedHashMap<>();
		for (final Patreon patreon : Patreon.PATREON_LIST) {
			tiers.computeIfAbsent(patreon.tierTitle, tier -> new ArrayList<>()).add(patreon.tierAmount < 1000 ? Text.translatable("options.mtr.anonymous").getString() : patreon.name);
			colours.put(patreon.tierTitle, patreon.tierColor);
		}
		tiers.forEach((tier, names) -> {
			rows.add(Option.info(() -> Text.literal(tier)).colour(0xFF000000 | colours.get(tier)));
			rows.add(Option.info(() -> Text.literal(String.join(", ", names))).colour(AureliaPalette.TEXT_DIM));
		});
	}

	@Override
	public void close() {
		settings.setDynamicTextureResolution(resolution);
		settings.setVehicleOscillationMultiplier(sway / 10.0);
		DynamicTextureCache.instance.refresh();
		Config.save();
		super.close();
	}
}
