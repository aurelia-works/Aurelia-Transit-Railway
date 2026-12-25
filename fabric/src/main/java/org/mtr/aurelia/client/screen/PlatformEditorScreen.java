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

/** A platform: where it is on its lines, how long trains wait at it, and its number. */
public final class PlatformEditorScreen extends AureliaFrame {

	private final Platform platform;
	private final boolean schedule;
	private final TextFieldWidget number;
	private final WaitTime wait;
	private final List<Route> routes;

	public PlatformEditorScreen(PlatformScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.platform.title"), parent);
		platform = AtrScreenData.savedRail(mtrScreen);
		schedule = AtrScreenData.hasSchedule(mtrScreen);
		number = EditorRows.field(platform.getName(), 10, platform::setName);
		wait = new WaitTime(platform.getDwellTime());
		routes = MtrBridge.dashboardData().routes.stream()
				.filter(route -> route.getRoutePlatforms().stream().anyMatch(stop -> stop.getPlatform().getId() == platform.getId()))
				.sorted(Comparator.comparing(route -> MtrBridge.displayName(route.getName())))
				.toList();
	}

	@Override
	protected int accent() {
		return routes.isEmpty() ? AureliaPalette.LINE_BUILD : 0xFF000000 | routes.get(0).getColor();
	}

	@Override
	protected Text board() {
		final Text shown = Text.translatable("gui.aurelia.stops.platform", number.getText());
		return platform.area == null ? shown : Text.literal(MtrBridge.displayName(platform.area.getName()) + "  ·  " + shown.getString());
	}

	@Override
	protected int maxWidth() {
		return 330;
	}

	@Override
	protected int maxHeight() {
		return routes.size() > 2 ? 280 : 236;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.edit.platform.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		if (schedule) {
			rows.addAll(wait.rows("gui.aurelia.edit.platform.wait", "gui.aurelia.edit.platform.wait.help"));
		}
		rows.add(EditorRows.row("gui.aurelia.edit.platform.number", number).help("gui.aurelia.edit.platform.number.help"));
		rows.add(Option.heading("gui.aurelia.edit.platform.lines"));
		if (routes.isEmpty()) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.edit.platform.no_lines")).colour(AureliaPalette.CAUTION));
		} else {
			final StopsNearby lines = new StopsNearby(platform, routes);
			rows.add(Option.widget(Text::empty, lines).wide().help(lines::help));
		}
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	@Override
	public void close() {
		platform.setDwellTime(wait.millis());
		MtrBridge.send(request -> request.addPlatform(platform));
		super.close();
	}
}
