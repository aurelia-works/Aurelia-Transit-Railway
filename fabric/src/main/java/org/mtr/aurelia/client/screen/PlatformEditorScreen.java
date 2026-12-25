package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.mod.screen.AtrScreenData;
import org.mtr.mod.screen.PlatformScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A platform: how long trains wait at it, its number, and the lines that stop there. */
public final class PlatformEditorScreen extends AureliaFrame {

	private final Platform platform;
	private final boolean schedule;
	private final TextFieldWidget number;
	private final WaitTime wait;

	public PlatformEditorScreen(PlatformScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.platform.title"), parent);
		platform = AtrScreenData.savedRail(mtrScreen);
		schedule = AtrScreenData.hasSchedule(mtrScreen);
		number = EditorRows.field(platform.getName(), 10, platform::setName);
		wait = new WaitTime(platform.getDwellTime());
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text board() {
		final Text shown = Text.translatable("gui.aurelia.stops.platform", number.getText());
		return platform.area == null ? shown : Text.literal(MtrBridge.displayName(platform.area.getName()) + "  ·  " + shown.getString());
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.edit.platform.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		if (schedule) {
			rows.add(Option.heading("gui.aurelia.edit.platform.wait"));
			rows.addAll(wait.rows("gui.aurelia.edit.platform.wait.help"));
		}
		rows.add(EditorRows.row("gui.aurelia.edit.platform.number", number).help("gui.aurelia.edit.platform.number.help"));
		rows.add(Option.heading("gui.aurelia.edit.platform.lines"));
		final List<Route> routes = MtrBridge.dashboardData().routes.stream()
				.filter(route -> route.getRoutePlatforms().stream().anyMatch(stop -> stop.getPlatform().getId() == platform.getId()))
				.sorted(Comparator.comparing(route -> MtrBridge.displayName(route.getName())))
				.toList();
		if (routes.isEmpty()) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.edit.platform.no_lines")).colour(AureliaPalette.CAUTION));
		}
		routes.forEach(route -> rows.add(EditorRows.line(route)));
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	@Override
	public void close() {
		platform.setDwellTime(wait.millis());
		MtrBridge.send(request -> request.addPlatform(platform));
		super.close();
	}
}
