package com.aureliatransit.architecture.client;

import com.aureliatransit.architecture.block.elevated.StyleCycle;
import com.aureliatransit.architecture.bridge.span.SpanSettings;
import com.aureliatransit.architecture.bridge.span.SpanStyle;
import com.aureliatransit.architecture.bridge.world.RailBridges;
import com.aureliatransit.architecture.client.interactive.EditorWidgets;
import com.aureliatransit.architecture.earthworks.EarthJob;
import com.aureliatransit.architecture.earthworks.EarthLook;
import com.aureliatransit.architecture.earthworks.EarthTool;
import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.station.AirportFeatures;
import com.aureliatransit.architecture.station.AirportPresets;
import com.aureliatransit.architecture.station.StationDescriptionParser;
import com.aureliatransit.architecture.station.StationPresets;
import com.aureliatransit.architecture.station.StationRecipe;
import com.aureliatransit.architecture.station.world.StationWrenchItem;
import com.aureliatransit.architecture.station.world.WrenchMode;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.TileGrid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The station wrench screen. The line map has the wrench's four jobs. Building a station, the live 3D preview
 * ({@link StationPreview}) leads and the choices stand beside it, or under it in a narrow window; what the pointer is on shows
 * in the preview before it is picked. City looks and real stations are one gallery of pictures ({@link StationThumbnails}).
 * Place comes first and Build it! once the outline of this design stands in the world. Choices only change the screen; each
 * action sends one packet (hand, action, description, choices) and closes the screen so the chat summary and the outline are
 * visible. Closing without an action saves changed choices. The server re-checks the operator level and bounds everything it
 * reads.
 */
public class StationWrenchScreen extends AureliaFrame {

	private static final String KEY = EditorWidgets.KEY + "station_wrench.";
	private static final String AIRPORT = EditorWidgets.KEY + "airport_wrench.";
	/** The size a fresh station gets when it becomes a terminus (as the parser gives a bare "terminus"). */
	private static final int TERMINUS_TRACKS = 8;
	private static final int TERMINUS_LENGTH = 160;
	/** Platform lengths the length slider steps through. */
	private static final int[] LENGTHS = {32, 48, 64, 96, 128, 160, 200, 250, 300};
	private static final int GAP = 6;
	/** The narrowest the choices get beside the preview, and the narrowest preview beside them; below that it goes on top. */
	private static final int MIN_OPTIONS = 148;
	private static final int MAX_OPTIONS = 240;
	private static final int MIN_PREVIEW = 120;
	/** Typing and sliding wait this long before the preview plans again, and pointing at a choice this long. */
	private static final long EDIT_DELAY_MS = 300;
	private static final long POINT_DELAY_MS = 120;
	private static final long FLASH_MS = 450;
	private static final int THUMBNAIL_WIDTH = 48;
	private static final int THUMBNAIL_HEIGHT = 30;
	/** About how wide a picture in the gallery is, and the room for its name. */
	private static final int TILE = 84;
	private static final int TILE_NAME = 12;
	private static final int[] BRIDGE_PIERS = {12, 16, 20, 24, 30, 40};
	private static final int[] BRIDGE_MASTS = {20, 30, 40, 50};
	private static final double[] BRIDGE_TOWERS = {0.75, 1, 1.25, 1.5};

	/** The earthworks choices, kept while the game runs so the next job starts from the last one. */
	private static EarthTool earthTool = EarthTool.LEVEL;
	private static int earthWidth;
	private static int earthHeight;
	private static EarthLook earthLook = EarthLook.STONE;

	/** A stop of the current job; GALLERY and MIX are pictures to pick from. */
	private enum View {BUILD, GALLERY, MIX, WORDS, FEATURES, PAINT}

	private final Hand hand;
	private final String initial;
	private final StationRecipe initialRecipe;
	private StationRecipe recipe;
	private WrenchMode mode;
	/** Whether the typed description is what gets planned, rather than the choices. */
	private boolean advanced;
	/** The typed text; {@code custom} once the player typed or picked a real station, else it follows the choices. */
	private String typed;
	private boolean custom;
	private boolean sent;
	private View view = View.BUILD;
	private final StationPreview preview = new StationPreview();
	private Box previewBox = new Box(0, 0, 0, 0);
	/** What the preview should show, and since when. */
	private String wanted = "";
	private long wantedAt;
	private long flashed;
	/** What a press on the choice under the pointer would give, or null. */
	private String peek;
	private SpanStyle bridgePeek;
	private EarthTool earthPeek;
	private boolean dragging;
	private boolean overPreview;
	private AureliaButton place;
	private AureliaButton buildIt;
	private OptionList list;
	private TileGrid gallery;
	private int galleryTile;
	private final Map<TileGrid.Tile, String> pictures = new HashMap<>();
	private TextFieldWidget field;

	public StationWrenchScreen(Hand hand, String description, StationRecipe recipe) {
		this(hand, description, recipe, modeOf(hand));
	}

	public StationWrenchScreen(Hand hand, String description, StationRecipe recipe, WrenchMode mode) {
		super(Text.translatable(KEY + "title"), null);
		this.hand = hand;
		this.initialRecipe = recipe;
		this.recipe = recipe;
		this.typed = description;
		this.mode = mode;
		// a description typed by hand (not the one the choices make) reopens there
		this.custom = mode == WrenchMode.STATION && !description.isEmpty() && !description.equals(recipe.description());
		this.advanced = custom;
		this.view = custom ? View.WORDS : View.BUILD;
		this.initial = description();
	}

	/** The stack's own mode, or Station when the screen is opened without a wrench in hand (the dev screenshot hook). */
	private static WrenchMode modeOf(Hand hand) {
		final MinecraftClient client = MinecraftClient.getInstance();
		return client.player == null ? WrenchMode.STATION : StationWrenchItem.mode(client.player.getStackInHand(hand));
	}

	/** Opens the screen for the wrench in {@code hand} of the local player, in the mode saved on that stack. */
	public static void open(Hand hand) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null && client.player.getStackInHand(hand).getItem() instanceof StationWrenchItem) {
			final ItemStack stack = client.player.getStackInHand(hand);
			client.setScreen(new StationWrenchScreen(hand, StationWrenchItem.description(stack), StationWrenchItem.recipe(stack),
					StationWrenchItem.mode(stack)));
		}
	}

	/** Opens the wrench in a named mode, saving it on the stack and telling the server; used by the old ids and the ATR menu. */
	public static void openMode(Hand hand, WrenchMode mode) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null && client.player.getStackInHand(hand).getItem() instanceof StationWrenchItem) {
			final ItemStack stack = client.player.getStackInHand(hand);
			StationWrenchItem.setMode(stack, mode);
			if (ClientPlayNetworking.canSend(ModPackets.STATION_WRENCH)) {
				ClientPlayNetworking.send(ModPackets.STATION_WRENCH, ModPackets.writeStationWrench(hand, StationWrenchItem.Action.MODE,
						StationWrenchItem.description(stack), StationWrenchItem.recipe(stack).encode(), mode));
			}
		}
		open(hand);
	}

	public static void openAirport(Hand hand) {
		openMode(hand, WrenchMode.AIRPORT);
	}

	// ---- the frame ----------------------------------------------------------------------------------------------------

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	public Text getTitle() {
		return mode.label();
	}

	@Override
	protected Text board() {
		return switch (view) {
			case BUILD -> mode.label();
			case GALLERY -> Text.translatable(KEY + "look.pick");
			case MIX -> Text.translatable(KEY + "mix.pick");
			case WORDS -> Text.translatable(KEY + "stop.words");
			case FEATURES -> Text.translatable(KEY + "stop.features");
			case PAINT -> Text.translatable(KEY + "stop.paint");
		};
	}

	@Override
	protected List<Line> lines() {
		final List<Line> lines = new ArrayList<>();
		for (final WrenchMode target : WrenchMode.values()) {
			final List<Stop> stops = new ArrayList<>();
			if (target == mode && mode == WrenchMode.STATION) {
				stops.add(stop("build", View.BUILD));
				stops.add(stop("gallery", View.GALLERY));
				stops.add(stop("words", View.WORDS));
			} else if (target == mode && mode == WrenchMode.AIRPORT) {
				stops.add(stop("build", View.BUILD));
				stops.add(stop("features", View.FEATURES));
				stops.add(stop("paint", View.PAINT));
			}
			lines.add(new Line(target.label(), AureliaPalette.LINE_BUILD, target == mode, () -> {
				if (target == mode) {
					show(View.BUILD);
				} else {
					switchMode(target);
				}
			}, stops));
		}
		return lines;
	}

	private Stop stop(String key, View to) {
		final boolean here = view == to || view == View.MIX && to == View.BUILD;
		return new Stop(Text.translatable(KEY + "stop." + key), here, () -> show(to));
	}

	private void show(View next) {
		// the buttons' own pages plan the buttons' station; the description page plans the typed one
		if (next == View.BUILD) {
			advanced = false;
		} else if (next == View.WORDS) {
			advanced = true;
			if (!custom) {
				typed = recipe.description();
			}
		}
		view = next;
		clearSearch();
		clearAndInit();
	}

	private void switchMode(WrenchMode target) {
		mode = target;
		advanced = false;
		view = View.BUILD;
		clearSearch();
		if (client != null && client.player != null) {
			final ItemStack stack = client.player.getStackInHand(hand);
			StationWrenchItem.setMode(stack, target);
			if (ClientPlayNetworking.canSend(ModPackets.STATION_WRENCH)) {
				ClientPlayNetworking.send(ModPackets.STATION_WRENCH, ModPackets.writeStationWrench(hand, StationWrenchItem.Action.MODE,
						description(), recipe.encode(), target));
			}
		}
		clearAndInit();
	}

	/** Cycles the mode from the mouse wheel while sneaking, or the V key, and tells the server so its next click uses it. */
	private void cycleMode(int step) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null) {
			return;
		}
		switchMode(mode.next(step));
		if (WrenchSettings.actionBar()) {
			client.player.sendMessage(mode.label(), true);
		}
	}

	/** From the pictures to the page they were opened from. */
	private void back() {
		show(advanced ? View.WORDS : View.BUILD);
	}

	private boolean picking() {
		return view == View.GALLERY || view == View.MIX;
	}

	@Override
	protected Text searchHint() {
		return picking() ? Text.translatable("gui.aurelia.kit.search") : null;
	}

	@Override
	protected void searched(String text) {
		fillGallery();
	}

	@Override
	protected Text hint() {
		if (overPreview && !picking() && mode == WrenchMode.STATION) {
			return Text.translatable(KEY + "preview.hint");
		}
		if (picking()) {
			return Text.translatable(KEY + (view == View.MIX ? "mix.tip" : "look.tip"));
		}
		return switch (mode) {
			case STATION, AIRPORT -> step();
			case BRIDGE -> Text.translatable(KEY + "bridge.hint");
			case EARTHWORKS -> Text.translatable(KEY + "earthworks.hint").append(" ").append(Text.translatable(KEY + "earthworks.hint2"));
		};
	}

	/** Which of Place and Build it! comes now, and why the other one waits. */
	private Text step() {
		return Text.translatable(KEY + (placed() ? "step.build" : StationHologramRenderer.showing() ? "step.again" : "step.place"));
	}

	/** Whether the outline in the world is the design on this screen, so it can be built. */
	private boolean placed() {
		return StationHologramRenderer.showing() && description().equals(initial);
	}

	@Override
	protected void build() {
		field = null;
		gallery = null;
		list = null;
		final boolean beside = body.w() >= MIN_OPTIONS + GAP + MIN_PREVIEW;
		Box controls = body;
		previewBox = new Box(0, 0, 0, 0);
		if (picking()) {
			if (beside) {
				controls = body.left(body.w() * 4 / 7);
				previewBox = body.afterLeft(controls.w() + GAP);
			}
			addGallery(controls);
		} else {
			if (mode == WrenchMode.BRIDGE || mode == WrenchMode.STATION && !beside) {
				final int high = Math.min(110, body.h() * 2 / 5);
				previewBox = body.top(high);
				controls = body.afterTop(high + 4);
			} else if (mode == WrenchMode.STATION) {
				controls = body.left(Math.max(MIN_OPTIONS, Math.min(MAX_OPTIONS, body.w() * 2 / 5)));
				previewBox = body.afterLeft(controls.w() + GAP);
			}
			list = addDrawableChild(new OptionList(controls, accent()));
			list.set(options());
		}
		buildFooter();
		if (mode == WrenchMode.STATION && view == View.WORDS) {
			setFocused(list);
			list.setFocused(field);
		}
		if (mode == WrenchMode.STATION && previewBox.w() > 0) {
			wanted = description();
			preview.show(wanted);
		}
	}

	/** Green goes to the one that comes now; Build it! waits until the outline of this very design stands. */
	private void showStep() {
		final boolean placed = placed();
		place.primary(!placed);
		buildIt.primary(placed);
		// with the particle outline the server does not say whether a plan stands, so Build it! stays open and the server answers
		buildIt.active = placed || HologramSettings.particles();
	}

	private void buildFooter() {
		buildIt = null;
		if (picking()) {
			foot(ScreenTexts.BACK, false, this::back);
		} else if (mode == WrenchMode.STATION || mode == WrenchMode.AIRPORT) {
			buildIt = foot(Text.translatable(KEY + "build_it"), false, () -> send(StationWrenchItem.Action.CONFIRM));
			place = foot(Text.translatable(KEY + "place_short"), true, () -> send(StationWrenchItem.Action.PLAN));
			showStep();
		} else if (mode == WrenchMode.EARTHWORKS) {
			foot(Text.translatable(KEY + "earthworks.build"), true,
					() -> run("atr_earthworks build " + earthTool.id() + " " + earthJob().width() + " " + earthJob().height() + " " + earthLook.id()));
		}
	}

	private List<Option> options() {
		return switch (mode) {
			case STATION -> switch (view) {
				case WORDS -> wordsOptions();
				default -> stationOptions();
			};
			case AIRPORT -> switch (view) {
				case FEATURES -> featureOptions();
				case PAINT -> paintOptions();
				default -> airportOptions();
			};
			case BRIDGE -> bridgeOptions();
			case EARTHWORKS -> earthworksOptions();
		};
	}

	// ---- station ------------------------------------------------------------------------------------------------------

	private List<Option> stationOptions() {
		final List<Option> options = new ArrayList<>();
		options.add(Option.action(() -> lookName(recipe.look()), () -> show(View.GALLERY)).detail(KEY + "look.change").help(KEY + "look.pick.tip")
				.picture(THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT, picture(lookDescription(recipe.look()))));
		options.add(Option.segments(KEY + "type", List.of(Text.translatable(KEY + "through"), Text.translatable(KEY + "terminus"), Text.translatable(KEY + "hub")),
				() -> recipe.hub() ? 2 : recipe.terminus() ? 1 : 0, this::setType).help(KEY + "type.tip")
				.pictures(WrenchPictures.WIDTH, WrenchPictures.HEIGHT, List.of(WrenchPictures.type(0), WrenchPictures.type(1), WrenchPictures.type(2)))
				.whilePointed(type -> peek = withType(type).description()));
		final int step = recipe.trackStep();
		options.add(Option.slider(step, StationRecipe.MAX_TRACKS, step, () -> recipe.tracks(), value -> set(recipe.withTracks((int) value)),
				value -> Text.translatable(KEY + "tracks_row", (int) value)));
		options.add(Option.slider(0, LENGTHS.length - 1, 1, () -> lengthStep(recipe.length()), value -> set(recipe.withLength(LENGTHS[(int) value])),
				value -> Text.translatable(KEY + "length_row", (int) value == lengthStep(recipe.length()) ? recipe.length() : LENGTHS[(int) value])));

		options.add(Option.segments(KEY + "platforms", List.of(StationRecipe.Platforms.values()).stream().map(value -> (Text) Text.literal(value.label())).toList(),
				() -> recipe.platforms().ordinal(), index -> set(recipe.withPlatforms(StationRecipe.Platforms.values()[index]))).help(KEY + "platforms.tip")
				.pictures(WrenchPictures.WIDTH, WrenchPictures.HEIGHT, List.of(StationRecipe.Platforms.values()).stream().map(WrenchPictures::platforms).toList())
				.whilePointed(index -> peek = recipe.withPlatforms(StationRecipe.Platforms.values()[index]).description()));
		options.add(Option.segments(KEY + "roof", List.of(StationRecipe.Roof.values()).stream().map(value -> (Text) Text.translatable(KEY + "roof." + value.name().toLowerCase(Locale.ROOT))).toList(),
				() -> recipe.roof().ordinal(), index -> set(recipe.withRoof(StationRecipe.Roof.values()[index]))).help(KEY + "roof.tip")
				.pictures(WrenchPictures.WIDTH, WrenchPictures.HEIGHT, List.of(StationRecipe.Roof.values()).stream().map(WrenchPictures::roof).toList())
				.whilePointed(index -> peek = recipe.withRoof(StationRecipe.Roof.values()[index]).description()));
		options.add(Option.action(KEY + "mix", () -> show(View.MIX))
				.detail(() -> recipe.mix() == null ? Text.translatable(KEY + "none") : Text.literal(recipe.mix().label())).help(KEY + "mix.tip").advanced());
		options.add(Option.slider(0, StationRecipe.MAX_WIDTH - StationRecipe.MIN_WIDTH + 1, 1,
				() -> recipe.width() <= 0 ? 0 : recipe.width() - StationRecipe.MIN_WIDTH + 1,
				value -> set(recipe.withWidth(width((int) value))),
				value -> Text.translatable(KEY + "width_row", width((int) value) == 0 ? Text.translatable(KEY + "width.auto")
						: Text.translatable(KEY + "width.blocks", width((int) value)))).help(KEY + "width.tip").advanced());
		options.add(Option.choice(() -> Text.translatable(KEY + "building_row", !recipe.building() ? ScreenTexts.NO
				: recipe.size() == StationRecipe.Size.AUTO ? ScreenTexts.YES : Text.literal(recipe.size().label())), () -> set(nextBuilding()))
				.help(() -> Text.translatable(KEY + (recipe.terminus() ? "building.terminus" : "building.tip"))).advanced());
		options.add(Option.widget(() -> Text.translatable(KEY + "name"), nameField()).wide().advanced());

		options.add(quiet("undo", StationWrenchItem.Action.UNDO));
		options.add(quiet("cancel_plan", StationWrenchItem.Action.CANCEL));
		return options;
	}

	private TextFieldWidget nameField() {
		final TextFieldWidget name = new TextFieldWidget(textRenderer, 0, 0, 100, 18, Text.translatable(KEY + "name"));
		name.setMaxLength(32);
		name.setText(recipe.name());
		name.setChangedListener(text -> set(recipe.withName(text)));
		return name;
	}

	private static int width(int step) {
		return step == 0 ? 0 : StationRecipe.MIN_WIDTH + step - 1;
	}

	/** The last length on the slider that is no longer than this one. */
	private static int lengthStep(int length) {
		int step = 0;
		while (step + 1 < LENGTHS.length && LENGTHS[step + 1] <= length) {
			step++;
		}
		return step;
	}

	private void set(StationRecipe value) {
		recipe = value;
	}

	/**
	 * Through, terminus or hub. A terminus (or hub) is a city's main station, so switching a station still at the default size
	 * makes it {@link #TERMINUS_TRACKS} tracks and {@link #TERMINUS_LENGTH} long; any size the player already chose is kept.
	 */
	private StationRecipe withType(int type) {
		StationRecipe value = type == 2 ? recipe.withHub(true) : recipe.withHub(false).withTerminus(type == 1);
		final StationRecipe fresh = StationRecipe.defaults();
		if (value.terminus() && recipe.tracks() == fresh.tracks() && recipe.length() == fresh.length()) {
			value = value.withTracks(TERMINUS_TRACKS).withLength(TERMINUS_LENGTH);
		}
		return value;
	}

	private void setType(int type) {
		set(withType(type));
		// the track slider's steps depend on the type
		list.set(options());
	}

	/** No building, then a building sized by the station, then compact, city and grand, then no building again. */
	private StationRecipe nextBuilding() {
		if (recipe.terminus()) {
			// a terminus always has its head building: only its size changes
			return recipe.withSize(StyleCycle.next(recipe.size()));
		}
		if (!recipe.building()) {
			return recipe.withBuilding(true).withSize(StationRecipe.Size.AUTO);
		}
		if (recipe.size() == StationRecipe.Size.GRAND) {
			return recipe.withBuilding(false).withSize(StationRecipe.Size.AUTO);
		}
		return recipe.withSize(StyleCycle.next(recipe.size()));
	}

	// ---- the gallery ----------------------------------------------------------------------------------------------------

	private static Text lookName(StationRecipe.Look look) {
		return look == StationRecipe.Look.AUTO ? Text.translatable(KEY + "look.auto") : Text.literal(look.label());
	}

	/** The station a look's picture shows: short, so its building fills the picture. */
	private static String lookDescription(StationRecipe.Look look) {
		return StationRecipe.defaults().withLook(look).withLength(48).description();
	}

	private static Option.Picture picture(String description) {
		return (context, x, y) -> StationThumbnails.draw(context, description, new Box(x, y, THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT));
	}

	private void addGallery(Box place) {
		final int room = place.w() - 12;
		final int columns = Math.max(2, Math.round(room / (float) TILE));
		galleryTile = room / columns - 2;
		gallery = addDrawableChild(new TileGrid(place, accent(), (int) (galleryTile / StationThumbnails.RATIO) + TILE_NAME));
		fillGallery();
	}

	private void fillGallery() {
		pictures.clear();
		final List<TileGrid.Tile> tiles = new ArrayList<>();
		if (view == View.MIX) {
			add(tiles, Text.translatable(KEY + "none"), lookDescription(recipe.look()), recipe.withMix(null).description(), () -> recipe.mix() == null, () -> pick(recipe.withMix(null)));
			for (final StationRecipe.Look look : StationRecipe.Look.values()) {
				if (look != StationRecipe.Look.AUTO && look != recipe.look()) {
					add(tiles, lookName(look), lookDescription(look), recipe.withMix(look).description(), () -> look == recipe.mix(), () -> pick(recipe.withMix(look)));
				}
			}
		} else {
			tiles.add(TileGrid.Tile.heading(Text.translatable(KEY + "gallery.looks")));
			for (final StationRecipe.Look look : StationRecipe.Look.values()) {
				add(tiles, lookName(look), lookDescription(look), recipe.withLook(look).description(), () -> !advanced && look == recipe.look(), () -> pick(recipe.withLook(look)));
			}
			tiles.add(TileGrid.Tile.heading(Text.translatable(KEY + "gallery.real")));
			for (final StationPresets.Preset preset : StationPresets.ALL) {
				add(tiles, Text.translatable(KEY + "preset." + preset.key()), preset.description(), preset.description(), () -> advanced && typed.equals(preset.description()), () -> {
					typed = preset.description();
					custom = true;
					show(View.WORDS);
				});
			}
		}
		gallery.set(tiles);
	}

	private void pick(StationRecipe value) {
		set(value);
		show(View.BUILD);
	}

	/** A picture with its name under it, unless the search leaves it out. */
	private void add(List<TileGrid.Tile> tiles, Text name, String picture, String description, BooleanSupplier chosen, Runnable press) {
		if (!name.getString().toLowerCase(Locale.ROOT).contains(searchText().strip().toLowerCase(Locale.ROOT))) {
			return;
		}
		final TileGrid.Tile tile = new TileGrid.Tile(name, galleryTile, (context, box) -> {
			StationThumbnails.draw(context, picture, new Box(box.x() + 1, box.y() + 1, box.w() - 2, box.h() - TILE_NAME));
			final String text = OptionList.fitted(textRenderer, name.getString(), box.w() - 4);
			context.drawText(textRenderer, text, box.x() + (box.w() - textRenderer.getWidth(text) + 1) / 2, box.bottom() - 10, chosen.getAsBoolean() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
		}, chosen, press);
		tiles.add(tile);
		pictures.put(tile, description);
	}

	// ---- in words -----------------------------------------------------------------------------------------------------

	private List<Option> wordsOptions() {
		field = descriptionField(KEY + "description", text -> custom = true);
		return List.of(
				Option.widget(() -> Text.translatable(KEY + "description"), field).wide(),
				Option.info(() -> Text.translatable(KEY + "example")).colour(AureliaPalette.TEXT_DIM),
				action("preview", StationWrenchItem.Action.PREVIEW).help(KEY + "preview.tip"),
				quiet("undo", StationWrenchItem.Action.UNDO),
				quiet("cancel_plan", StationWrenchItem.Action.CANCEL),
				Option.action(KEY + "studio", StationStudioClient::open).help(KEY + "studio.tip"),
				// forgets everything the wrench remembers (choices, typed description, Studio design) and starts again
				Option.action(KEY + "clear", () -> {
					recipe = StationRecipe.defaults();
					typed = "";
					custom = false;
					show(View.BUILD);
				}).help(KEY + "clear.tip"));
	}

	private TextFieldWidget descriptionField(String key, java.util.function.Consumer<String> changed) {
		final TextFieldWidget text = new TextFieldWidget(textRenderer, 0, 0, 100, 18, Text.translatable(key));
		text.setMaxLength(StationDescriptionParser.MAX_INPUT);
		text.setText(typed);
		text.setChangedListener(value -> {
			typed = value;
			changed.accept(value);
		});
		return text;
	}

	// ---- airport ------------------------------------------------------------------------------------------------------

	private List<Option> airportOptions() {
		field = descriptionField(AIRPORT + "description", value -> { });
		final List<Option> options = new ArrayList<>();
		for (final AirportPresets.Preset preset : AirportPresets.ALL) {
			options.add(Option.action(AIRPORT + "preset." + preset.key(), () -> field.setText(preset.description()))
					.chosen(() -> typed.equals(preset.description())).help(() -> Text.literal(summary(preset.description()))).tile());
		}
		options.add(Option.widget(() -> Text.translatable(AIRPORT + "description"), field).wide());
		options.add(quiet("undo", StationWrenchItem.Action.UNDO));
		options.add(quiet("cancel_plan", StationWrenchItem.Action.CANCEL));
		return options;
	}

	/** One switch per visible feature; they write the same plain words the server parses. */
	private List<Option> featureOptions() {
		final List<Option> options = new ArrayList<>();
		for (final AirportFeatures.Feature feature : AirportFeatures.Feature.values()) {
			options.add(Option.toggle(Text.translatable(AirportFeatures.langKey(feature)), () -> AirportFeatures.enabled(typed, feature),
					() -> typed = AirportFeatures.set(typed, feature, !AirportFeatures.enabled(typed, feature))));
		}
		return options;
	}

	/** Looks of the smooth yellow lines round taxiway curves, kept in this client's wrench.json. */
	private List<Option> paintOptions() {
		return List.of(
				Option.toggle(Text.translatable(AIRPORT + "curve_paint"), WrenchSettings::curvePaint, WrenchSettings::toggleCurvePaint)
						.help(AIRPORT + "curve_paint.tip"),
				Option.choice(() -> Text.translatable(AIRPORT + "paint_width", WrenchSettings.paintWidth()), WrenchSettings::cyclePaintWidth)
						.help(AIRPORT + "paint_width.tip"),
				Option.toggle(Text.translatable(AIRPORT + "curve_fill"), WrenchSettings::curveFill, WrenchSettings::toggleCurveFill)
						.help(AIRPORT + "curve_fill.tip"));
	}

	// ---- bridge -------------------------------------------------------------------------------------------------------

	private List<Option> bridgeOptions() {
		double[] towers = BRIDGE_TOWERS;
		return List.of(
				Option.segments(Text.empty(), List.of(SpanStyle.values()).stream().map(style -> (Text) Text.literal(style.label())).toList(),
						() -> span().style().ordinal(), index -> setSpan(span().withStyle(SpanStyle.values()[index]))).help(KEY + "bridge.style.tip")
						.pictures(WrenchPictures.BRIDGE_WIDTH, WrenchPictures.HEIGHT, List.of(SpanStyle.values()).stream().map(WrenchPictures::bridge).toList())
						.whilePointed(index -> bridgePeek = SpanStyle.values()[index]),
				Option.slider(1, 6, 1, () -> span().halfWidth(), value -> {
					final SpanSettings span = span();
					setSpan(new SpanSettings(span.style(), (int) value, span.pierSpacing(), span.masts(), span.mastSpacing(), span.towerScale(), span.portals()));
				}, value -> Text.translatable(KEY + "bridge.width", (int) value * 2 + 1)).help(KEY + "bridge.width.tip"),
				Option.choice(() -> Text.translatable(KEY + "bridge.piers", span().pierSpacing()), () -> {
					final SpanSettings span = span();
					setSpan(new SpanSettings(span.style(), span.halfWidth(), next(BRIDGE_PIERS, span.pierSpacing()), span.masts(), span.mastSpacing(),
							span.towerScale(), span.portals()));
				}).help(KEY + "bridge.piers.tip"),
				Option.toggle(Text.translatable(KEY + "bridge.masts"), () -> span().masts(), () -> {
					final SpanSettings span = span();
					setSpan(new SpanSettings(span.style(), span.halfWidth(), span.pierSpacing(), !span.masts(), span.mastSpacing(), span.towerScale(), span.portals()));
				}).help(KEY + "bridge.masts.tip"),
				Option.choice(() -> Text.translatable(KEY + "bridge.mast_spacing", span().mastSpacing()), () -> {
					final SpanSettings span = span();
					setSpan(new SpanSettings(span.style(), span.halfWidth(), span.pierSpacing(), span.masts(), next(BRIDGE_MASTS, span.mastSpacing()),
							span.towerScale(), span.portals()));
				}).help(KEY + "bridge.mast_spacing.tip").enabled(() -> span().masts()),
				Option.choice(() -> Text.translatable(KEY + "bridge.towers", Math.round(span().towerScale() * 100)), () -> {
					final SpanSettings span = span();
					int tower = 0;
					for (int i = 0; i < towers.length; i++) {
						if (Math.abs(towers[i] - span.towerScale()) < 0.01) {
							tower = i;
						}
					}
					setSpan(new SpanSettings(span.style(), span.halfWidth(), span.pierSpacing(), span.masts(), span.mastSpacing(),
							towers[(tower + 1) % towers.length], span.portals()));
				}).help(KEY + "bridge.towers.tip"),
				Option.toggle(Text.translatable(KEY + "bridge.portals"), () -> span().portals(), () -> {
					final SpanSettings span = span();
					setSpan(new SpanSettings(span.style(), span.halfWidth(), span.pierSpacing(), span.masts(), span.mastSpacing(), span.towerScale(), !span.portals()));
				}).help(KEY + "bridge.portals.tip"),
				Option.choice(() -> Text.translatable(KEY + "bridge.lights." + WrenchSettings.towerLights()), WrenchSettings::cycleTowerLights)
						.help(KEY + "bridge.lights.tip").advanced(),
				command("bridge.undo", "atr_bridge undo"));
	}

	/** The bridge choices on the wrench in this screen's hand. */
	private SpanSettings span() {
		return client == null || client.player == null ? SpanSettings.DEFAULT : RailBridges.settings(client.player.getStackInHand(hand));
	}

	/** Saves bridge choices on the wrench here and on the server. */
	private void setSpan(SpanSettings settings) {
		if (client != null && client.player != null) {
			RailBridges.setSettings(client.player.getStackInHand(hand), settings);
			if (ClientPlayNetworking.canSend(RailBridges.SETTINGS_PACKET)) {
				ClientPlayNetworking.send(RailBridges.SETTINGS_PACKET, RailBridges.write(hand, settings));
			}
		}
	}

	private static int next(int[] values, int current) {
		for (final int value : values) {
			if (value > current) {
				return value;
			}
		}
		return values[0];
	}

	// ---- earthworks ---------------------------------------------------------------------------------------------------

	private List<Option> earthworksOptions() {
		final List<Option> options = new ArrayList<>();
		final EarthTool[] tools = EarthTool.values();
		options.add(Option.segments(Text.empty(), List.of(tools).stream().map(tool -> (Text) Text.translatable(KEY + "earthworks.tool." + tool.id())).toList(), () -> earthTool.ordinal(), index -> {
			earthTool = tools[index];
			earthWidth = 0;
			earthHeight = 0;
		}).pictures(WrenchPictures.WIDTH, WrenchPictures.HEIGHT, List.of(tools).stream().map(WrenchPictures::earth).toList())
				.whilePointed(index -> earthPeek = tools[index])
				.help(() -> Text.translatable(KEY + "earthworks.tool." + (earthPeek == null ? earthTool : earthPeek).id() + ".tip")));
		options.add(Option.slider(1, EarthJob.MAX_WIDTH, 2, () -> earthJob().width(), value -> earthWidth = (int) value,
				value -> Text.translatable(KEY + "earthworks.width", (int) value)).help(KEY + "earthworks.width.tip").enabled(() -> earthTool.usesWidth()));
		options.add(Option.slider(EarthJob.MIN_HEIGHT, EarthJob.MAX_HEIGHT, 1, () -> earthJob().height(), value -> earthHeight = (int) value,
				value -> Text.translatable(KEY + "earthworks.height", (int) value)).help(KEY + "earthworks.height.tip").enabled(() -> earthTool.usesHeight()));
		options.add(Option.choice(() -> Text.translatable(KEY + "earthworks.look", Text.translatable(KEY + "earthworks.look." + earthLook.id())),
				() -> earthLook = earthLook.next()).help(KEY + "earthworks.look.tip"));
		options.add(command("earthworks.points", "atr_earthworks points").tile());
		options.add(command("earthworks.undo", "atr_earthworks undo").tile());
		options.add(command("earthworks.clear", "atr_earthworks clear").tile());
		return options;
	}

	/** The sizes the earthworks sliders show and send: the tool's own until the player changes them, kept in range. */
	private static EarthJob earthJob() {
		final EarthJob.Point origin = new EarthJob.Point(0, 0, 0);
		return new EarthJob(earthTool, origin, origin, earthWidth, earthHeight, earthLook);
	}

	private Option command(String key, String command) {
		return Option.action(KEY + key, () -> run(command)).help(KEY + key + ".tip");
	}

	/** Runs a command and closes. */
	private void run(String command) {
		sent = true;
		close();
		if (client != null && client.player != null) {
			client.player.networkHandler.sendChatCommand(command);
		}
	}

	// ---- shared -------------------------------------------------------------------------------------------------------

	/** What the server plans: the typed text on the description and airport pages, the choices' description otherwise. */
	private String description() {
		if (mode == WrenchMode.AIRPORT) {
			return typed.strip();
		}
		return mode == WrenchMode.STATION && advanced ? typed.strip() : recipe.description();
	}

	/** An action beside the way forward: dim, and its explanation says what it takes back. */
	private Option quiet(String key, StationWrenchItem.Action action) {
		return action(key, action).help(KEY + key + ".tip").colour(AureliaPalette.TEXT_DIM).tile();
	}

	private Option action(String key, StationWrenchItem.Action action) {
		return Option.action(KEY + key, () -> send(action));
	}

	private void send(StationWrenchItem.Action action) {
		sent = true;
		ClientPlayNetworking.send(ModPackets.STATION_WRENCH, ModPackets.writeStationWrench(hand, action, description(), recipe.encode(), mode));
		close();
	}

	/** An airport's description short enough for the help line: its first four facts. */
	private static String summary(String description) {
		final String[] facts = description.split(", ");
		return String.join(", ", java.util.Arrays.copyOfRange(facts, facts.length > 1 ? 1 : 0, Math.min(5, facts.length)));
	}

	// ---- preview and input --------------------------------------------------------------------------------------------

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		StationThumbnails.frame(preview.busy());
		overPreview = previewBox.contains(mouseX, mouseY);
		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		if (previewBox.w() > 0 && mode == WrenchMode.BRIDGE) {
			context.fillGradient(previewBox.x(), previewBox.y(), previewBox.right(), previewBox.bottom(), StationPreview.SKY, AureliaPalette.STAGE_FLOOR);
			// eighty blocks fill a narrow window; a wide one shows more of the bridge
			WrenchPictures.bridge(context, previewBox.x(), previewBox.y() + 2, previewBox.w(), previewBox.h() - 2, bridgePeek == null ? span() : span().withStyle(bridgePeek),
					Math.max(80, previewBox.w() / 3));
			AureliaChrome.frame(context, previewBox.x(), previewBox.y(), previewBox.w(), previewBox.h(), AureliaPalette.LINE);
		} else if (previewBox.w() > 0) {
			preview.render(context, previewBox.x(), previewBox.y(), previewBox.right(), previewBox.bottom());
			final float left = 1 - AureliaMotion.progress(flashed, FLASH_MS);
			if (left > 0) {
				AureliaChrome.frame(context, previewBox.x(), previewBox.y(), previewBox.w(), previewBox.h(), AureliaChrome.fade(accent(), left));
			}
		}
		// the rows and pictures drawn after this say again what the pointer is on
		peek = gallery == null || gallery.pointed() == null ? null : pictures.get(gallery.pointed());
		bridgePeek = null;
		earthPeek = null;
	}

	@Override
	public void tick() {
		super.tick();
		if (mode == WrenchMode.STATION && previewBox.w() > 0) {
			final String next = peek == null ? description() : peek;
			if (!next.equals(wanted)) {
				wanted = next;
				wantedAt = AureliaMotion.now();
			} else if (wantedAt > 0 && AureliaMotion.now() - wantedAt >= (peek == null ? EDIT_DELAY_MS : POINT_DELAY_MS)) {
				wantedAt = 0;
				preview.show(next);
				flashed = AureliaMotion.now();
			}
		}
		// the design was changed, or the outline came or went: the green button moves
		if (buildIt != null) {
			showStep();
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (mode == WrenchMode.STATION && previewBox.contains(mouseX, mouseY)) {
			dragging = true;
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		dragging = false;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (dragging) {
			preview.drag(button, deltaX, deltaY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	protected boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
		if (client != null && client.player != null && client.player.isSneaking()) {
			cycleMode(amount > 0 ? 1 : -1);
			return true;
		}
		if (previewBox.contains(mouseX, mouseY)) {
			preview.zoom(amount);
			return true;
		}
		return super.onMouseScrolled(mouseX, mouseY, amount);
	}

	private boolean typing() {
		return getFocused() instanceof TextFieldWidget || getFocused() instanceof OptionList options && options.getFocused() instanceof TextFieldWidget;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		// R resets the preview's camera and V cycles the mode, unless a text field is being typed in
		if (keyCode == GLFW.GLFW_KEY_R && !typing() && previewBox.w() > 0) {
			preview.reset();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_V && !typing()) {
			cycleMode(1);
			return true;
		}
		// Esc in a list to pick from goes back instead of closing the wrench
		if (keyCode == GLFW.GLFW_KEY_ESCAPE && picking()) {
			back();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void removed() {
		preview.close();
		StationThumbnails.rest();
		if (mode != WrenchMode.STATION && mode != WrenchMode.AIRPORT) {
			return;
		}
		if (!sent && (!description().equals(initial) || !recipe.equals(initialRecipe))) {
			sent = true;
			ClientPlayNetworking.send(ModPackets.STATION_WRENCH,
					ModPackets.writeStationWrench(hand, StationWrenchItem.Action.SAVE, description(), recipe.encode(), mode));
		}
	}
}
