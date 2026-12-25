package org.mtr.perfbench;

import com.aureliatransit.architecture.block.entity.TextSignBlockEntity;
import com.aureliatransit.architecture.block.entity.WayfindingSignBlockEntity;
import com.aureliatransit.architecture.client.StationWrenchScreen;
import com.aureliatransit.architecture.client.TextSignEditScreen;
import com.aureliatransit.architecture.client.fare.CardHistoryScreen;
import com.aureliatransit.architecture.client.interactive.InfoTextEditScreen;
import com.aureliatransit.architecture.client.live.LiveShots;
import com.aureliatransit.architecture.client.live.StationPickerScreen;
import com.aureliatransit.architecture.client.timetable.PocketTimetableScreen;
import com.aureliatransit.architecture.client.wayfinding.ExitSettingsScreen;
import com.aureliatransit.architecture.client.wayfinding.PassengerTerminalScreen;
import com.aureliatransit.architecture.client.wayfinding.WayfindingEditScreen;
import com.aureliatransit.architecture.fare.CardHistory;
import com.aureliatransit.architecture.station.StationRecipe;
import com.aureliatransit.architecture.station.world.WrenchMode;
import com.aureliatransit.architecture.timetable.PocketSheet;
import com.aureliatransit.architecture.timetable.PocketTimetableItem;
import com.aureliatransit.architecture.transit.StationAssociation;
import com.aureliatransit.architecture.wayfinding.ExitInfo;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.road.fabric.client.hub.HubScreen;
import org.mtr.aurelia.road.fabric.client.tool.PanelMoveScreen;
import org.mtr.aurelia.road.fabric.client.tool.QuestionScreen;
import org.mtr.aurelia.road.fabric.client.tool.RadiusScreen;
import org.mtr.aurelia.road.tool.Question;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Dev only: the station, sign, passenger and road screens for {@link PanelShots}. */
final class ScreenShots {

	private static final String WRENCH = "screen.aurelia_transit_architecture.station_wrench.";
	private static final String LONG = "Saint Bartholomew's Cathedral Interchange North";

	static void add(BiConsumer<String, Function<Screen, Screen>> shot) {
		shot.accept("40-wrench", parent -> wrench(WrenchMode.STATION));
		shot.accept("40-wrench-words", parent -> press(wrench(WrenchMode.STATION), WRENCH + "stop.words"));
		shot.accept("40-wrench-gallery", parent -> press(wrench(WrenchMode.STATION), WRENCH + "stop.gallery"));
		shot.accept("40-wrench-gallery-pointed", parent -> point(press(wrench(WrenchMode.STATION), WRENCH + "stop.gallery"), org.mtr.aurelia.client.ui.TileGrid.class, 0.7, 0.75));
		shot.accept("40-wrench-gallery-search", parent -> {
			final Screen screen = press(wrench(WrenchMode.STATION), WRENCH + "stop.gallery");
			PanelShots.widgets(screen).filter(net.minecraft.client.gui.widget.TextFieldWidget.class::isInstance).findFirst()
					.ifPresent(field -> ((net.minecraft.client.gui.widget.TextFieldWidget) field).setText("ham"));
			return screen;
		});
		shot.accept("40-wrench-gallery-real", parent -> scroll(press(wrench(WrenchMode.STATION), WRENCH + "stop.gallery"), -9));
		// a picture pressed: the page it leads to
		shot.accept("40-wrench-gallery-picked", parent -> {
			final Screen screen = press(wrench(WrenchMode.STATION), WRENCH + "stop.gallery");
			PanelShots.widgets(screen).filter(org.mtr.aurelia.client.ui.TileGrid.class::isInstance).findFirst()
					.ifPresent(grid -> screen.mouseClicked(grid.getX() + grid.getWidth() * 0.7, grid.getY() + grid.getHeight() * 0.75, 0));
			return screen;
		});
		// the roofs and platforms are below the first rows; the pointer stands on one of them
		shot.accept("40-wrench-roofs", parent -> scroll(wrench(WrenchMode.STATION), -8));
		shot.accept("40-wrench-roofs-pointed", parent -> at(scroll(wrench(WrenchMode.STATION), -8), 0.33, 0.6));
		shot.accept("40-wrench-advanced", parent -> press(wrench(WrenchMode.STATION), "gui.aurelia.kit.advanced"));
		shot.accept("40-wrench-mix", parent -> press(press(wrench(WrenchMode.STATION), "gui.aurelia.kit.advanced"), WRENCH + "mix"));
		shot.accept("40-wrench-airport", parent -> wrench(WrenchMode.AIRPORT));
		shot.accept("40-wrench-airport-features", parent -> press(wrench(WrenchMode.AIRPORT), WRENCH + "stop.features"));
		shot.accept("40-wrench-airport-paint", parent -> press(wrench(WrenchMode.AIRPORT), WRENCH + "stop.paint"));
		shot.accept("40-wrench-bridge", parent -> wrench(WrenchMode.BRIDGE));
		shot.accept("40-wrench-earthworks", parent -> wrench(WrenchMode.EARTHWORKS));

		shot.accept("41-hub", parent -> new HubScreen());
		for (final String stop : new String[]{"palette", "nodes", "world", "settings"}) {
			shot.accept("41-hub-" + stop, parent -> press(new HubScreen(), "stratos.hub." + stop));
		}
		shot.accept("41-question", parent -> new QuestionScreen(new Question(org.mtr.aurelia.road.tool.HudModel.Text.of("Replace the road here?"),
				org.mtr.aurelia.road.tool.HudModel.Text.of("A road already crosses this one. Choose what happens to it before anything is built."),
				List.of(new Question.Choice("rebuild", "Rebuild in Vanilla"), new Question.Choice("keep", "Keep the old road"), new Question.Choice("cancel", "Cancel")))));
		shot.accept("41-radius", parent -> new RadiusScreen());
		shot.accept("41-panel-move", parent -> new PanelMoveScreen(null));

		shot.accept("42-sign", parent -> sign("station_name_sign", LONG));
		shot.accept("42-sign-direction", parent -> sign("direction_sign", LONG));
		shot.accept("42-sign-platform", parent -> sign("platform_number_sign", "Platform"));
		shot.accept("42-info", parent -> {
			final BlockPos pos = here();
			MinecraftClient.getInstance().world.setBlockState(pos, state("information_case"));
			return new InfoTextEditScreen(pos, new com.aureliatransit.architecture.text.ConfigurableTextData(LONG, List.of("Lifts at both ends", "Tickets on the lower level", LONG),
					com.aureliatransit.architecture.text.TextAlignment.LEFT, com.aureliatransit.architecture.text.AccentPalette.NONE),
					((com.aureliatransit.architecture.block.InfoDisplayBlock) state("information_case").getBlock()).getLayout());
		});

		shot.accept("43-pids", parent -> LiveShots.pids(here(), state("platform_pids")));
		shot.accept("43-pids-station", parent -> row(LiveShots.pids(here(), state("concourse_board")), 1));
		shot.accept("43-speaker", parent -> LiveShots.speaker(here(), state("wall_speaker")));
		shot.accept("43-ads", parent -> LiveShots.ads(here(), state("ad_screen")));
		shot.accept("43-ads-picked", parent -> {
			final Screen screen = LiveShots.ads(here(), state("ad_screen"));
			MinecraftClient.getInstance().setScreen(screen);
			PanelShots.widgets(screen).filter(net.minecraft.client.gui.widget.TextFieldWidget.class::isInstance).findFirst()
					.ifPresent(field -> ((net.minecraft.client.gui.widget.TextFieldWidget) field).setText("https://example.com/posters/saint-bartholomews-cathedral-summer-festival.png"));
			press(screen, "screen.aurelia_transit_architecture.ad_screen_add");
			return row(screen, 1);
		});
		shot.accept("43-picker", parent -> row(new StationPickerScreen(parent, here(), StationAssociation.AUTO, () -> true, picked -> {
		}), 2));

		shot.accept("44-wayfinding", parent -> wayfinding("hanging_wayfinding_sign"));
		shot.accept("44-wayfinding-board", parent -> wayfinding("station_info_board"));
		shot.accept("44-wayfinding-pylon", parent -> wayfinding("entrance_pylon"));
		shot.accept("44-exits", parent -> new ExitSettingsScreen(null, List.of(new ExitInfo("A", List.of("Town Hall", "Central Library", "Harbour Road")),
				new ExitInfo("B", List.of(LONG))), List.of(), () -> true, settings -> {
		}));

		for (final String tab : new String[]{"home", "departures", "map", "station", "plan"}) {
			shot.accept("45-terminal-" + tab, parent -> {
				final BlockPos pos = here();
				final PassengerTerminalScreen screen = new PassengerTerminalScreen(pos, new WayfindingSignBlockEntity(pos, state("passenger_info_terminal")));
				MinecraftClient.getInstance().setScreen(screen);
				final int index = List.of("home", "departures", "map", "station", "plan").indexOf(tab);
				PanelShots.widgets(screen).filter(org.mtr.aurelia.client.ui.TileGrid.class::isInstance).findFirst()
						.ifPresent(grid -> screen.mouseClicked(grid.getX() + (grid.getWidth() - 8) * (index + 0.5) / 5, grid.getY() + 12, 0));
				return screen;
			});
		}
		shot.accept("46-pocket", parent -> {
			final ItemStack stack = new ItemStack(Items.PAPER);
			final List<String> lines = new ArrayList<>();
			for (int i = 0; i < 14; i++) {
				lines.add(String.format("%02d:%02d  Line %d to %s", 6 + i, i * 4, i % 3 + 1, i == 2 ? LONG : "Harbour"));
			}
			PocketTimetableItem.write(stack, new PocketSheet.Sheet(LONG, PocketSheet.Kind.TIMETABLE, lines));
			return new PocketTimetableScreen(stack);
		});
		shot.accept("46-card", parent -> {
			final ItemStack stack = new ItemStack(Items.PAPER);
			final long now = System.currentTimeMillis();
			CardHistory.write(stack, List.of(new CardHistory.Tap(LONG, true, 0, now - 7_200_000), new CardHistory.Tap("Harbour", false, 3, now - 6_000_000),
					new CardHistory.Tap("Harbour", true, 0, now - 3_000_000), new CardHistory.Tap(LONG, false, 12, now - 1_800_000),
					new CardHistory.Tap("Town Hall", true, 0, now - 300_000)));
			return new CardHistoryScreen(stack);
		});
		shot.accept("46-card-new", parent -> new CardHistoryScreen(new ItemStack(Items.PAPER)));
	}

	/** Turns the wheel over the middle of the screen's first list or pictures. */
	private static Screen scroll(Screen screen, double amount) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.currentScreen != screen) {
			client.setScreen(screen);
		}
		for (final net.minecraft.client.gui.Element child : List.copyOf(screen.children())) {
			if (child instanceof org.mtr.aurelia.client.ui.OptionList list) {
				list.mouseScrolled(0, 0, amount);
				return screen;
			} else if (child instanceof org.mtr.aurelia.client.ui.TileGrid grid) {
				grid.mouseScrolled(0, 0, amount);
				return screen;
			}
		}
		return screen;
	}

	/** Puts the pointer on a control of the open screen, at a part of its width and height. */
	private static Screen point(Screen screen, Class<?> control, double across, double down) {
		PanelShots.widgets(screen).filter(control::isInstance).findFirst()
				.ifPresent(widget -> PanelShots.pointer(widget.getX() + widget.getWidth() * across, widget.getY() + widget.getHeight() * down));
		return screen;
	}

	/** Puts the pointer at a part of the open screen's width and height. */
	private static Screen at(Screen screen, double across, double down) {
		PanelShots.pointer(screen.width * across, screen.height * down);
		return screen;
	}

	private static Screen wrench(WrenchMode mode) {
		return new StationWrenchScreen(Hand.MAIN_HAND, "", StationRecipe.defaults(), mode);
	}

	private static BlockPos here() {
		return MinecraftClient.getInstance().player.getBlockPos().up(3);
	}

	private static BlockState state(String id) {
		return Registries.BLOCK.get(new Identifier("aurelia_transit_architecture", id)).getDefaultState();
	}

	private static Screen sign(String id, String text) {
		final BlockPos pos = here();
		final TextSignBlockEntity sign = new TextSignBlockEntity(pos, state(id));
		final TextSignEditScreen screen = new TextSignEditScreen(pos, sign);
		MinecraftClient.getInstance().setScreen(screen);
		PanelShots.widgets(screen).filter(net.minecraft.client.gui.widget.TextFieldWidget.class::isInstance).findFirst()
				.ifPresent(field -> ((net.minecraft.client.gui.widget.TextFieldWidget) field).setText(text));
		return screen;
	}

	private static Screen wayfinding(String id) {
		final BlockPos pos = here();
		return new WayfindingEditScreen(pos, new WayfindingSignBlockEntity(pos, state(id)));
	}

	/** Opens {@code screen} and presses its first control whose text starts with the translation of {@code key}. */
	private static Screen press(Screen screen, String key) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.currentScreen != screen) {
			client.setScreen(screen);
		}
		String text = Text.translatable(key, "").getString();
		final int colon = text.indexOf(':');
		final String start = (colon < 0 ? text : text.substring(0, colon)).strip();
		PanelShots.widgets(screen).filter(widget -> widget.active && (widget.getMessage().getString().startsWith(start)
						|| key.endsWith(".advanced") && widget.getMessage().getString().endsWith(start)))
				.findFirst().ifPresent(widget -> widget.onClick(widget.getX() + 2, widget.getY() + 2));
		return screen;
	}

	/** Opens a list screen and clicks a two-line row of its list. */
	private static Screen row(Screen screen, int row) {
		MinecraftClient.getInstance().setScreen(screen);
		PanelShots.widgets(screen).filter(org.mtr.aurelia.client.ui.PickList.class::isInstance).findFirst()
				.ifPresent(list -> list.mouseClicked(list.getX() + 20, list.getY() + 12 + row * 24, 0));
		return screen;
	}
}
