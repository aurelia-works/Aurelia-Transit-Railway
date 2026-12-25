package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.LineStarterClient;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.screen.panel.PanelSettings;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.dashboard.DashboardParentAccess;
import org.mtr.aurelia.sound.SoundProfileStore;
import org.mtr.mod.InitClient;
import org.mtr.mod.config.Config;
import org.mtr.mod.packet.PacketFetchNetworkData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * ATR's main menu: a line map of pages on the left, the open page's options beside it, and a search over all of them.
 * What is on a page is in {@link PanelPages}. Home shows new builders the way to a first train line instead.
 */
public final class AureliaPanelScreen extends AureliaFrame implements DashboardParentAccess {

	/** The four lines of the map, each in its own colour. */
	public enum Group {
		HOME(AureliaPalette.LINE_HOME), BUILD(AureliaPalette.LINE_BUILD), WORLD(AureliaPalette.LINE_WORLD), SETTINGS(AureliaPalette.LINE_SETTINGS);

		final int colour;

		Group(int colour) {
			this.colour = colour;
		}
	}

	/**
	 * One stop of a line. Every existing tab constant stays under its original name so {@code PanelShots},
	 * {@code VisualShots}, and add-on/internal callers keep compiling.
	 */
	public enum Tab {
		HOME(Group.HOME),
		ARCHITECTURE(Group.BUILD), BUILDER(Group.BUILD), ROUTES(Group.BUILD), TIMETABLE(Group.BUILD), TOOLS(Group.BUILD),
		MAP(Group.WORLD), PASSENGERS(Group.WORLD), VEHICLES(Group.WORLD), ZIP(Group.WORLD), ENGINE(Group.WORLD), DRIVING(Group.WORLD),
		RENDERING(Group.SETTINGS), SOUND(Group.SETTINGS), TRAIN_SOUND(Group.SETTINGS), RIDING(Group.SETTINGS), PANTOGRAPH(Group.SETTINGS), LOOK(Group.SETTINGS), PACKS(Group.SETTINGS);

		public final Group group;

		Tab(Group group) {
			this.group = group;
		}

		/** The group's sections in list order; the first is what clicking the group opens. */
		public static List<Tab> of(Group group) {
			final List<Tab> tabs = new ArrayList<>();
			for (final Tab tab : values()) {
				if (tab.group == group) {
					tabs.add(tab);
				}
			}
			return tabs;
		}
	}

	/** How long Home waits for the server before it shows what it knows. */
	private static final int HOME_WAIT_TICKS = 5 * 20;

	private Tab tab;
	private PanelPages pages;
	private OptionList list;
	private boolean firstLine;
	private boolean loading;
	private int homeState;
	private int waited;
	private int ticks;
	/** The first-line page asks for the network again each time the panel opens: a line may have been made since. */
	private boolean networkAsked;

	public AureliaPanelScreen(@Nullable Screen parent) {
		this(parent, Tab.HOME);
	}

	public AureliaPanelScreen(@Nullable Screen parent, Tab tab) {
		super(Text.translatable("gui.aurelia.panel.short"), parent);
		this.tab = tab;
	}

	@Override
	protected void build() {
		if (pages == null) {
			pages = new PanelPages(this, client);
		}
		final OptionList before = list;
		list = addDrawableChild(new OptionList(body, accent()));
		if (before != null && !searchText().isBlank()) {
			searched(searchText());
		} else {
			refresh();
		}
	}

	/** Makes the open page again, where it was scrolled to. */
	void refresh() {
		if (list == null || !searchText().isBlank()) {
			return;
		}
		if (tab == Tab.HOME) {
			final boolean canBuild = ClientOperators.isOperatorOrCreative(client);
			loading = canBuild && PanelHome.unknown() && waited < HOME_WAIT_TICKS;
			firstLine = canBuild && PanelHome.firstLine();
			homeState = PanelHome.state();
			list.whenEmpty(Text.translatable("gui.aurelia.home.loading"));
			list.set(loading ? List.of() : firstLine ? pages.firstLine() : pages.of(tab));
		} else {
			list.set(pages.of(tab));
		}
	}

	/** Goes to a page. */
	void show(Tab target) {
		if (target != tab || !searchText().isBlank()) {
			tab = target;
			clearSearch();
			clearAndInit();
		}
	}

	@Override
	protected void searched(String text) {
		list.toTop();
		if (text.isBlank()) {
			list.search("");
			refresh();
			return;
		}
		final List<Option> all = new ArrayList<>();
		// some settings are on two pages; one of them is enough here
		final Set<String> names = new HashSet<>();
		for (final Tab each : Tab.values()) {
			if (each != Tab.HOME) {
				all.add(Option.heading(key(each)));
				pages.of(each).stream().filter(option -> !option.isHeading() && names.add(option.name())).forEach(all::add);
			}
		}
		list.set(all);
		list.search(text);
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.panel.search");
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected List<Line> lines() {
		final List<Line> lines = new ArrayList<>();
		for (final Group group : Group.values()) {
			final List<Tab> tabs = Tab.of(group);
			final List<Stop> stops = new ArrayList<>();
			if (tabs.size() > 1) {
				tabs.forEach(each -> stops.add(new Stop(Text.translatable(key(each)), each == tab, () -> show(each))));
			}
			lines.add(new Line(Text.translatable("gui.aurelia.panel.group." + group.name().toLowerCase(Locale.ROOT)), group.colour, tab.group == group, () -> show(tabs.get(0)), stops));
		}
		return lines;
	}

	private static String key(Tab tab) {
		return "gui.aurelia.panel.tab." + tab.name().toLowerCase(Locale.ROOT);
	}

	@Override
	protected Text board() {
		if (!searchText().isBlank()) {
			return Text.translatable("gui.aurelia.kit.search");
		}
		return Text.translatable(tab == Tab.HOME && firstLine ? "gui.aurelia.home.new.title" : key(tab));
	}

	@Override
	protected int accent() {
		return tab.group.colour;
	}

	@Override
	protected Text hint() {
		if (!searchText().isBlank()) {
			return Text.translatable("gui.aurelia.panel.search.hint");
		}
		return Text.translatable(tab == Tab.HOME && firstLine ? "gui.aurelia.home.new.hint" : key(tab) + ".about");
	}

	@Override
	protected Text corner() {
		final int minutes = PanelSettings.minutesOfDay(client);
		return Text.literal(String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60));
	}

	/** A paused single player world never answers, and Home asks the server about the railway. */
	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (tab != Tab.HOME) {
			return;
		}
		if (firstLine && !networkAsked) {
			networkAsked = true;
			InitClient.REGISTRY_CLIENT.sendPacketToServer(PacketFetchNetworkData.create());
		}
		final boolean arrived = loading && (PacketFetchNetworkData.ensureLoaded() || ++waited >= HOME_WAIT_TICKS);
		// once a second on the full page: the depot check looks at every depot
		if (arrived || (firstLine || ++ticks % 20 == 0) && homeState != PanelHome.state()) {
			refresh();
		}
	}

	@Override
	public void close() {
		Config.save();
		SoundProfileStore.save();
		super.close();
	}

	@Override
	@Nullable
	public Screen atr$parentScreen() {
		return parent;
	}
}
