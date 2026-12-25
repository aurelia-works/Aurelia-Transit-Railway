package com.aureliatransit.architecture.client.wayfinding;

import com.aureliatransit.architecture.block.entity.WayfindingSignBlockEntity;
import com.aureliatransit.architecture.block.wayfinding.WayfindingPanelSpec;
import com.aureliatransit.architecture.block.wayfinding.WayfindingPlateBlock;
import com.aureliatransit.architecture.block.wayfinding.WayfindingSignBlock;
import com.aureliatransit.architecture.client.interactive.EditorWidgets;
import com.aureliatransit.architecture.client.live.StationPickerScreen;
import com.aureliatransit.architecture.client.wayfinding.logic.ClientServiceMessages;
import com.aureliatransit.architecture.transit.StationAssociation;
import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.text.AccentPalette;
import com.aureliatransit.architecture.text.PanelLayout;
import com.aureliatransit.architecture.text.SignArrow;
import com.aureliatransit.architecture.wayfinding.BadgeShape;
import com.aureliatransit.architecture.wayfinding.BoardView;
import com.aureliatransit.architecture.wayfinding.StationBoardLayout;
import com.aureliatransit.architecture.wayfinding.LanguageLayout;
import com.aureliatransit.architecture.wayfinding.LineBadge;
import com.aureliatransit.architecture.wayfinding.Pictogram;
import com.aureliatransit.architecture.wayfinding.ServiceType;
import com.aureliatransit.architecture.wayfinding.Wayfinding;
import com.aureliatransit.architecture.wayfinding.WayfindingData;
import com.aureliatransit.architecture.wayfinding.WayfindingLayout;
import com.aureliatransit.architecture.wayfinding.WayfindingPanelKind;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Editor of the shared {@link WayfindingData}, used by every wayfinding block. Only the fields the block's
 * {@link WayfindingPanelKind} actually shows appear (see {@link Fields}); fields that are hidden keep their stored value.
 * The preview runs the same {@link WayfindingLayout} as the in-world renderer. The data is sent once when the screen closes.
 */
public class WayfindingEditScreen extends AureliaFrame {

	/** Common transit line colours (RGB); the named accent colours are appended at class load. */
	private static final List<Integer> PALETTE = new ArrayList<>(List.of(
			0x0066B3, 0xE87722, 0x00A651, 0xD4202F, 0x7A2E8E, 0xFFC20E, 0x00A3AD, 0x8B5A2B, 0xE6509B, 0x8CC63E, 0x6E7378, 0x1B1B1B));

	static {
		for (final AccentPalette accent : AccentPalette.values()) {
			if (accent != AccentPalette.NONE && !PALETTE.contains(accent.rgb())) {
				PALETTE.add(accent.rgb());
			}
		}
	}

	/**
	 * Which controls a panel kind shows.
	 */
	record Fields(boolean station, boolean secondary, boolean code, boolean lines, boolean arrow, boolean destination, boolean service, boolean platform,
	              boolean exit, boolean street, boolean transfers, boolean pictogram, boolean accent, boolean view) {

		static Fields of(WayfindingPanelKind kind) {
			return switch (kind) {
				case ENTRANCE_PYLON -> new Fields(true, true, true, true, false, false, false, false, true, false, false, true, true, false);
				case WALL_DIRECTION, HANGING_DIRECTION -> new Fields(false, false, false, true, true, true, true, false, false, false, false, true, true, false);
				case STREET -> new Fields(false, false, false, false, true, false, false, false, false, true, true, true, true, false);
				case PICTOGRAM -> new Fields(false, false, false, false, false, true, false, false, false, false, false, true, true, false);
				case PLATFORM -> new Fields(true, false, false, true, true, true, true, true, false, false, false, false, true, false);
				case EXIT -> new Fields(true, false, false, false, true, true, false, false, true, false, false, true, true, false);
				case BUS_STOP -> new Fields(true, false, true, true, false, false, false, false, false, false, false, false, false, false);
				case TERMINAL -> new Fields(true, true, true, true, false, false, false, false, false, true, true, false, true, false);
				case BOARD -> new Fields(true, false, false, true, true, true, false, true, false, true, true, false, false, true);
				// drawn from MTR with nothing to edit; the block never opens the editor for these
				case LINE_DIAGRAM, NETWORK_MAP, NEXT_STATIONS, NEXT_TRAIN -> new Fields(false, false, false, false, false, false, false, false, false, false, false, false, false, false);
			};
		}
	}

	private final BlockPos pos;
	private final WayfindingSignBlockEntity sign;
	private final WayfindingPanelSpec spec;
	private final WayfindingPanelKind kind;
	private final Fields fields;
	/** The data as stored when the editor opened; the screen only sends when the result differs from it. */
	private final WayfindingData initial;
	/** Values the widgets start from: {@link #initial}, or the edited state restored after the station picker. */
	private WayfindingData seed;
	private StationAssociation association;
	private boolean switching;
	private final int rowLength;

	private boolean autoStation;
	private boolean autoLines;
	private SignArrow arrow;
	private ServiceType service;
	private LanguageLayout languageLayout;
	private Pictogram pictogram;
	private AccentPalette accent;
	private BoardView view;
	private final String[] badgeLabel = new String[WayfindingData.MAX_LINES];
	private final int[] badgeColor = new int[WayfindingData.MAX_LINES];
	private final BadgeShape[] badgeShape = new BadgeShape[WayfindingData.MAX_LINES];

	private TextFieldWidget stationField;
	private TextFieldWidget secondaryField;
	private TextFieldWidget codeField;
	private TextFieldWidget destinationField;
	private TextFieldWidget serviceLabelField;
	private TextFieldWidget platformField;
	private TextFieldWidget exitField;
	private TextFieldWidget streetField;
	private TextFieldWidget transfersField;

	private PanelLayout.Panel preview = PanelLayout.Panel.EMPTY;
	private boolean previewDirty = true;
	private boolean sent;
	private boolean created;
	private final TextFieldWidget[] badgeFields = new TextFieldWidget[WayfindingData.MAX_LINES];
	private OptionList list;
	private Box previewBox;

	public WayfindingEditScreen(BlockPos pos, WayfindingSignBlockEntity sign) {
		super(Text.translatable(EditorWidgets.KEY + "wf_edit"), null);
		this.pos = pos;
		this.sign = sign;
		this.spec = sign.spec();
		this.kind = sign.panelKind();
		this.fields = Fields.of(kind);
		this.initial = sign.getWayfinding();
		this.seed = initial;
		this.association = initial.association();
		this.autoStation = initial.autoStation();
		this.autoLines = initial.autoLines();
		this.arrow = initial.arrow();
		this.service = initial.serviceType();
		this.languageLayout = initial.languageLayout();
		this.pictogram = initial.pictogram();
		this.accent = initial.accent();
		this.view = initial.view();
		for (int i = 0; i < badgeLabel.length; i++) {
			final LineBadge badge = i < initial.lines().size() ? initial.lines().get(i) : null;
			badgeLabel[i] = badge == null ? "" : badge.label();
			badgeColor[i] = badge == null ? PALETTE.get(i % PALETTE.size()) : badge.rgb();
			badgeShape[i] = badge == null ? BadgeShape.ROUNDED : badge.shape();
		}
		this.rowLength = sign.getWorld() != null && sign.getCachedState().getBlock() instanceof WayfindingSignBlock block
				? block.rowLength(sign.getWorld(), pos, sign.getCachedState()) : 1;
	}

	private float panelWidth() {
		return spec == null ? 16 : spec.panelWidth(rowLength);
	}

	private float panelHeight() {
		return spec == null ? 8 : spec.height();
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected void build() {
		if (!created) {
			created = true;
			createFields();
		}
		final EditorWidgets.Stage places = EditorWidgets.stage(body, panelWidth(), panelHeight(), 140, 64);
		previewBox = places.sign();
		list = addDrawableChild(new OptionList(places.controls(), accent()).set(options()));
		previewDirty = true;
	}

	private void createFields() {
		if (fields.station()) {
			stationField = field(WayfindingData.MAX_NAME, seed.stationName(), stationKey());
		}
		if (fields.secondary()) {
			secondaryField = field(WayfindingData.MAX_NAME, seed.secondaryName(), "wf_secondary");
		}
		if (fields.code()) {
			codeField = field(WayfindingData.MAX_CODE, seed.stationCode(), codeKey());
		}
		if (fields.exit()) {
			exitField = field(WayfindingData.MAX_EXIT_LABEL, seed.exitLabel(), "wf_exit");
		}
		if (fields.platform()) {
			platformField = field(WayfindingData.MAX_PLATFORM, seed.platform(), "wf_platform");
		}
		if (fields.street()) {
			streetField = field(WayfindingData.MAX_STREET, seed.streetLabel(), "wf_street");
		}
		if (fields.destination()) {
			destinationField = field(WayfindingData.MAX_DESTINATION, seed.destination(), destinationKey());
		}
		if (fields.transfers()) {
			transfersField = field(WayfindingData.MAX_TRANSFERS, seed.transfers(), "wf_transfers");
		}
		if (fields.service()) {
			serviceLabelField = field(WayfindingData.MAX_SERVICE_LABEL, seed.serviceLabel(), "wf_service_label");
		}
		if (fields.lines()) {
			for (int i = 0; i < badgeFields.length; i++) {
				final int index = i;
				badgeFields[i] = field(LineBadge.MAX_LABEL, badgeLabel[i], "wf_badge");
				badgeFields[i].setChangedListener(text -> {
					final boolean appears = badgeLabel[index].isBlank() != text.isBlank();
					badgeLabel[index] = text;
					previewDirty = true;
					if (appears) {
						list.set(options());
					}
				});
			}
		}
	}

	private List<Option> options() {
		final List<Option> options = new ArrayList<>();
		if (fields.view()) {
			options.add(EditorWidgets.choice(List.of(BoardView.values()), () -> view, value -> tr("wf_view", tr("wf_view." + value.id())), value -> {
				view = value;
				previewDirty = true;
			}));
			// per-exit settings of the Exits view (A3)
			options.add(Option.action(() -> tr("wf_exits_button", seed.exitSettings().size()), this::openExitSettings));
		}
		if (fields.station()) {
			options.add(Option.action(() -> tr("wf_station_change"), this::openStationPicker).detail(this::associationText));
			options.add(EditorWidgets.choice(List.of(Boolean.TRUE, Boolean.FALSE), () -> autoStation, value -> tr(value ? "auto_on" : "auto_off"), value -> {
				autoStation = value;
				previewDirty = true;
			}));
			add(options, stationKey(), stationField, true);
		}
		add(options, "wf_secondary", secondaryField, true);
		add(options, codeKey(), codeField, false);
		add(options, "wf_exit", exitField, false);
		add(options, "wf_platform", platformField, false);
		add(options, "wf_street", streetField, true);
		// the station information board has street and destination: its "trains this side" view shows the destination (1.3.1)
		add(options, destinationKey(), destinationField, true);
		add(options, "wf_transfers", transfersField, true);
		if (fields.arrow()) {
			options.add(EditorWidgets.arrows(() -> arrow, value -> {
				arrow = value;
				previewDirty = true;
			}));
		}
		if (fields.service()) {
			options.add(EditorWidgets.choice(List.of(ServiceType.values()), () -> service,
					value -> tr("wf_service", tr("wf_service." + value.name().toLowerCase(Locale.ROOT))), value -> {
						service = value;
						previewDirty = true;
					}));
			add(options, "wf_service_label", serviceLabelField, true);
		}
		if (fields.lines()) {
			options.add(Option.heading(EditorWidgets.KEY + "wf_badges"));
			options.add(EditorWidgets.choice(List.of(Boolean.TRUE, Boolean.FALSE), () -> autoLines, value -> tr(value ? "wf_lines_auto" : "wf_lines_manual"), value -> {
				autoLines = value;
				previewDirty = true;
			}).help(EditorWidgets.KEY + "wf_badges.tip"));
			for (int i = 0; i < badgeFields.length; i++) {
				final int index = i;
				// the filled badges and one empty one after them
				if (i == 0 || !badgeLabel[i].isBlank() || !badgeLabel[i - 1].isBlank()) {
					options.add(Option.widget(() -> tr("line", index + 1), badgeFields[i]));
				}
				if (!badgeLabel[i].isBlank()) {
					final List<Integer> colours = new ArrayList<>(PALETTE);
					if (!colours.contains(badgeColor[i])) {
						colours.add(0, badgeColor[i]);
					}
					options.add(EditorWidgets.swatches(tr("line_colour", index + 1), colours.stream().map(rgb -> 0xFF000000 | rgb).toList(), () -> colours.indexOf(badgeColor[index]), at -> {
						badgeColor[index] = colours.get(at);
						previewDirty = true;
					}, at -> Text.literal(String.format(Locale.ROOT, "#%06X", colours.get(at)))));
				}
			}
		}
		if (fields.pictogram() || fields.accent() || fields.secondary()) {
			options.add(Option.heading(EditorWidgets.KEY + "look_heading"));
		}
		if (fields.pictogram()) {
			final Pictogram[] all = Pictogram.values();
			final int[] pointed = {-1};
			options.add(Option.segments(tr("wf_symbol"), java.util.Arrays.stream(all).map(each -> (Text) Text.empty()).toList(), () -> pictogram.ordinal(), index -> {
				pictogram = all[index];
				previewDirty = true;
			}).pictures(18, 18, java.util.Arrays.stream(all).map(this::symbol).toList()).whilePointed(index -> pointed[0] = index)
					.help(() -> tr("wf_pictogram." + (pointed[0] < 0 ? pictogram : all[pointed[0]]).name().toLowerCase(Locale.ROOT))));
		}
		if (fields.accent()) {
			options.add(EditorWidgets.accentChoice(tr("accent"), () -> accent, value -> {
				accent = value;
				previewDirty = true;
			}));
		}
		if (fields.secondary()) {
			options.add(EditorWidgets.choice(List.of(LanguageLayout.values()), () -> languageLayout,
					value -> tr("wf_layout", tr("wf_layout." + value.name().toLowerCase(Locale.ROOT))), value -> {
						languageLayout = value;
						previewDirty = true;
					}));
		}
		return options;
	}

	private Option.Picture symbol(Pictogram pictogram) {
		if (pictogram == Pictogram.NONE) {
			return (context, x, y) -> context.fill(x + 6, y + 8, x + 12, y + 9, AureliaPalette.TEXT_DIM);
		}
		final PanelLayout.Panel panel = WayfindingLayout.symbol(pictogram, 10, AureliaPalette.TEXT, s -> textRenderer.getWidth(s));
		return (context, x, y) -> EditorWidgets.drawPreview(context, textRenderer, panel, x, y, 10, 10, 1.8F, AureliaPalette.CHROME);
	}

	private static void add(List<Option> options, String nameKey, TextFieldWidget field, boolean wide) {
		if (field != null) {
			final Option option = Option.widget(() -> tr(nameKey), field);
			options.add(wide ? option.wide() : option);
		}
	}

	private static Text tr(String key, Object... args) {
		return Text.translatable(EditorWidgets.KEY + key, args);
	}

	private String stationKey() {
		return kind == WayfindingPanelKind.BUS_STOP ? "wf_stop" : "wf_station";
	}

	private String codeKey() {
		return kind == WayfindingPanelKind.BUS_STOP ? "wf_stop_code" : "wf_code";
	}

	private Text associationText() {
		if (association.isAuto()) {
			return tr("wf_station_source.auto");
		}
		final String name = com.aureliatransit.architecture.transit.StationData.provider().listStations(512).stream()
				.filter(station -> station.id() == association.stationId()).map(station -> station.displayName()).findFirst().orElse("#" + association.stationId());
		return tr("wf_station_source.manual", name);
	}

	private void openStationPicker() {
		final WayfindingData edited = current();
		switching = true;
		client.setScreen(new StationPickerScreen(this, pos, association, () -> !sign.isRemoved(), picked -> {
			association = picked;
			seed = edited.withAssociation(picked);
			previewDirty = true;
		}));
	}

	private void openExitSettings() {
		final WayfindingData edited = current();
		switching = true;
		final java.util.List<com.aureliatransit.architecture.wayfinding.ExitInfo> mtrExits = Wayfinding.resolve(pos, edited.withExitSettings(List.of())).allExits();
		client.setScreen(new ExitSettingsScreen(this, mtrExits, edited.exitSettings(), () -> !sign.isRemoved(), settings -> {
			seed = edited.withExitSettings(settings);
			previewDirty = true;
		}));
	}

	private String destinationKey() {
		return kind == WayfindingPanelKind.PICTOGRAM ? "wf_caption" : kind == WayfindingPanelKind.EXIT ? "wf_exit_text" : "wf_destination";
	}

	private TextFieldWidget field(int maxLength, String value, String nameKey) {
		final TextFieldWidget field = new TextFieldWidget(textRenderer, 0, 0, 100, 18, tr(nameKey));
		field.setMaxLength(maxLength);
		field.setText(value);
		field.setChangedListener(text -> previewDirty = true);
		return field;
	}

	private static String text(TextFieldWidget field, String fallback) {
		return field == null ? fallback : field.getText();
	}

	private WayfindingData current() {
		final List<LineBadge> lines = new ArrayList<>();
		if (fields.lines()) {
			for (int i = 0; i < badgeLabel.length; i++) {
				if (!badgeLabel[i].isBlank()) {
					lines.add(new LineBadge(badgeLabel[i], badgeColor[i], badgeShape[i]));
				}
			}
		} else {
			lines.addAll(seed.lines());
		}
		return new WayfindingData(fields.station() ? autoStation : seed.autoStation(), text(stationField, seed.stationName()),
				text(secondaryField, seed.secondaryName()), text(codeField, seed.stationCode()), lines, fields.lines() ? autoLines : seed.autoLines(),
				fields.arrow() ? arrow : seed.arrow(), text(destinationField, seed.destination()), fields.service() ? service : seed.serviceType(),
				text(serviceLabelField, seed.serviceLabel()), text(platformField, seed.platform()), text(exitField, seed.exitLabel()),
				text(streetField, seed.streetLabel()), text(transfersField, seed.transfers()), fields.secondary() ? languageLayout : seed.languageLayout(),
				fields.pictogram() ? pictogram : seed.pictogram(), fields.accent() ? accent : seed.accent(),
				fields.station() ? association : seed.association(), fields.view() ? view : seed.view(), seed.exitSettings());
	}

	@Override
	public void tick() {
		if (sign.isRemoved()) {
			sent = true;
			close();
		}
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		if (previewDirty) {
			previewDirty = false;
			final WayfindingData data = current();
			preview = kind == WayfindingPanelKind.BOARD
					? StationBoardLayout.layout(Wayfinding.resolve(pos, data), data.view(), ClientServiceMessages.allFor(Wayfinding.resolve(pos, data).messageStation()), data.exitSettings(), panelWidth(),
					panelHeight(), spec == null ? 0xFFFFFFFF : spec.textColor(), s -> textRenderer.getWidth(s))
					: kind == WayfindingPanelKind.TERMINAL
					? TerminalFace.layout(Wayfinding.resolve(pos, data, com.aureliatransit.architecture.wayfinding.SuffixContext.TERMINALS), panelWidth(), panelHeight(), spec == null ? 0xFFFFFFFF : spec.textColor(), s -> textRenderer.getWidth(s))
					: WayfindingLayout.layout(Wayfinding.resolve(pos, data), kind, panelWidth(), panelHeight(), spec == null ? 0xFFFFFFFF : spec.textColor(),
					s -> textRenderer.getWidth(s));
		}
		EditorWidgets.drawPreview(context, textRenderer, preview, previewBox, panelWidth(), panelHeight(), spec == null ? 0xFF2C2F33 : spec.faceColor());
	}

	@Override
	public void removed() {
		if (sent || switching) {
			switching = false;
			return;
		}
		sent = true;
		final WayfindingData data = current();
		if (!data.equals(initial)) {
			ClientPlayNetworking.send(ModPackets.UPDATE_WAYFINDING, ModPackets.writeWayfinding(pos, data));
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/**
	 * Opens the editor for the wayfinding block entity at {@code pos}, if there is one.
	 */
	public static void open(BlockPos pos) {
		final net.minecraft.client.MinecraftClient client = net.minecraft.client.MinecraftClient.getInstance();
		if (client.world != null && client.world.getBlockEntity(pos) instanceof WayfindingSignBlockEntity sign && sign.getCachedState().getBlock() instanceof WayfindingPlateBlock) {
			client.setScreen(new WayfindingEditScreen(pos, sign));
		}
	}
}
