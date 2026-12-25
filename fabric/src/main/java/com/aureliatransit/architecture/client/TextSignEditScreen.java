package com.aureliatransit.architecture.client;

import com.aureliatransit.architecture.block.NameSignBlock;
import com.aureliatransit.architecture.block.TextLayout;
import com.aureliatransit.architecture.block.TextSignBlock;
import com.aureliatransit.architecture.block.entity.TextSignBlockEntity;
import com.aureliatransit.architecture.client.interactive.EditorWidgets;
import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.text.AccentPalette;
import com.aureliatransit.architecture.block.elevated.ElevatedKinds;
import com.aureliatransit.architecture.block.elevated.LiftStatusPanelBlock;
import com.aureliatransit.architecture.text.LiftPanelLayout;
import com.aureliatransit.architecture.text.PanelLayout;
import com.aureliatransit.architecture.text.SignPanels;
import com.aureliatransit.architecture.text.RouteBadge;
import com.aureliatransit.architecture.text.SignArrow;
import com.aureliatransit.architecture.text.SignData;
import com.aureliatransit.architecture.text.SignStyle;
import com.aureliatransit.architecture.text.TextAlignment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Editor for every sign kind. Which controls appear depends on the sign's {@link SignStyle}; a live preview uses the
 * same layout code as the in-world renderer. Sent on close.
 */
public class TextSignEditScreen extends AureliaFrame {

	private static final int PREVIEW_MAX_HEIGHT = 56;

	private final BlockPos pos;
	private final TextSignBlockEntity sign;
	private final TextLayout layout;
	private final SignStyle style;
	private final SignData initial;
	private final int rowLength;

	private TextFieldWidget primaryField;
	private TextFieldWidget secondaryField;
	private TextFieldWidget platformField;
	private final List<TextFieldWidget> routeFields = new ArrayList<>();
	private final RouteBadge[] routeState = new RouteBadge[SignStyle.MAX_ROUTES];
	private TextAlignment alignment;
	private AccentPalette accent;
	private SignArrow arrow;
	private boolean auto;
	/** Lift status panel only (A8); null for every other sign. */
	private final ElevatedKinds.LiftStatus initialStatus;
	private ElevatedKinds.LiftStatus status;
	/** Name signs only: the look (operator board) and mount the row is switched to when the screen closes; null otherwise. */
	private final NameSignBlock initialLook;
	private NameSignBlock look;
	private boolean wall;

	private PanelLayout.Panel preview = PanelLayout.Panel.EMPTY;
	private boolean previewDirty = true;
	private boolean sent;
	private int previewHeight;

	public TextSignEditScreen(BlockPos pos, TextSignBlockEntity sign) {
		super(Text.translatable(EditorWidgets.KEY + "edit_sign"), null);
		this.pos = pos;
		this.sign = sign;
		this.layout = sign.getLayout();
		this.style = layout == null ? SignStyle.STATION : layout.style();
		this.initial = sign.getData();
		this.alignment = initial.alignment();
		this.accent = initial.accent();
		this.arrow = initial.arrow();
		this.auto = initial.autoName();
		this.initialStatus = sign.getCachedState().getBlock() instanceof LiftStatusPanelBlock ? sign.getCachedState().get(LiftStatusPanelBlock.STATUS) : null;
		this.status = initialStatus;
		this.initialLook = sign.getCachedState().getBlock() instanceof NameSignBlock name ? name : null;
		this.look = initialLook;
		this.wall = initialLook != null && sign.getCachedState().get(NameSignBlock.WALL);
		for (int i = 0; i < routeState.length; i++) {
			routeState[i] = i < initial.routes().size() ? initial.routes().get(i) : new RouteBadge("", AccentPalette.NONE);
		}
		this.rowLength = sign.getWorld() != null && sign.getCachedState().getBlock() instanceof TextSignBlock block && layout != null && layout.joins()
				? TextSignBlockEntityRenderer.rowLength(sign.getWorld(), pos, sign.getCachedState(), block) : 1;
	}

	private float panelWidth() {
		return layout != null && layout.joins() ? rowLength * 16 - 2.5F : layout == null ? 13.5F : layout.width();
	}

	private float panelHeight() {
		return layout == null ? 8 : layout.height();
	}

	private static Text tr(String key, Object... args) {
		return Text.translatable(EditorWidgets.KEY + key, args);
	}

	@Override
	protected int maxWidth() {
		return 440;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected void build() {
		final boolean first = primaryField == null;
		if (first) {
			primaryField = field(SignData.MAX_PRIMARY, initial.primary(), style.isNumberPlate() ? "caption" : "name");
			secondaryField = style.hasSecondary() ? field(SignData.MAX_SECONDARY, initial.secondary(), "secondary") : null;
			platformField = style.hasPlatform() ? field(SignData.MAX_PLATFORM, initial.platform(), "platform") : null;
			for (int i = 0; style.hasRoutes() && i < SignStyle.MAX_ROUTES; i++) {
				final int index = i;
				final TextFieldWidget routeField = field(RouteBadge.MAX_LABEL, routeState[i].label(), "route");
				routeField.setChangedListener(text -> {
					routeState[index] = new RouteBadge(text, routeState[index].color());
					previewDirty = true;
				});
				routeFields.add(routeField);
			}
		}
		previewHeight = Math.min(PREVIEW_MAX_HEIGHT, body.h() / 4);
		final OptionList list = addDrawableChild(new OptionList(body.afterTop(previewHeight + 8), accent()).set(options()));
		if (first) {
			setFocused(list);
			list.setFocused(primaryField);
		}
		previewDirty = true;
	}

	private List<Option> options() {
		final List<Option> options = new ArrayList<>();
		options.add(Option.widget(() -> tr(style.isNumberPlate() ? "caption" : "name"), primaryField));
		if (style.hasAutoName() && style.hasArrow()) {
			options.add(EditorWidgets.choice(List.of(Boolean.FALSE, Boolean.TRUE), () -> auto, value -> tr(value ? "auto_on" : "auto_off"), value -> {
				auto = value;
				previewDirty = true;
			}));
		}
		if (secondaryField != null) {
			options.add(Option.widget(() -> tr("secondary"), secondaryField));
		}
		if (platformField != null) {
			options.add(Option.widget(() -> tr("platform"), platformField));
		}
		if (style.hasPlatform() && style.hasArrow()) {
			options.add(EditorWidgets.choice(List.of(SignArrow.values()), () -> arrow, EditorWidgets::arrowLabel, value -> {
				arrow = value;
				previewDirty = true;
			}));
		}
		if (status != null) {
			options.add(EditorWidgets.choice(List.of(ElevatedKinds.LiftStatus.values()), () -> status,
					value -> tr("lift_status", LiftPanelLayout.status(value.ordinal()).label()), value -> {
						status = value;
						previewDirty = true;
					}));
		}
		if (!routeFields.isEmpty()) {
			options.add(Option.heading(EditorWidgets.KEY + "routes_heading"));
			for (int i = 0; i < routeFields.size(); i++) {
				final int index = i;
				options.add(Option.widget(() -> tr("line", index + 1), routeFields.get(i)));
				options.add(EditorWidgets.accentChoice(() -> routeState[index].color(), value -> tr("route_colour", EditorWidgets.accentName(value)), value -> {
					routeState[index] = new RouteBadge(routeState[index].label(), value);
					previewDirty = true;
				}));
			}
		}
		options.add(Option.heading(EditorWidgets.KEY + "look_heading"));
		options.add(EditorWidgets.accentChoice(() -> accent, EditorWidgets::accentLabel, value -> {
			accent = value;
			previewDirty = true;
		}));
		if (look != null) {
			options.add(EditorWidgets.choice(NameSignBlock.looks(), () -> look, value -> tr("sign_look", value.getName()), value -> look = value));
			options.add(EditorWidgets.choice(List.of(Boolean.FALSE, Boolean.TRUE), () -> wall, value -> tr(value ? "mount_wall" : "mount_stand"), value -> wall = value));
		}
		if (style.hasPlatform() && style.hasArrow() || !style.hasArrow()) {
			options.add(EditorWidgets.choice(List.of(TextAlignment.values()), () -> alignment, EditorWidgets::alignmentLabel, value -> {
				alignment = value;
				previewDirty = true;
			}).advanced());
		}
		return options;
	}

	private TextFieldWidget field(int maxLength, String value, String nameKey) {
		final TextFieldWidget field = new TextFieldWidget(textRenderer, 0, 0, 100, 18, tr(nameKey));
		field.setMaxLength(maxLength);
		field.setText(value);
		field.setChangedListener(text -> previewDirty = true);
		return field;
	}

	private SignData current() {
		final List<RouteBadge> routes = new ArrayList<>(Arrays.asList(routeState));
		return new SignData(primaryField.getText(), secondaryField == null ? "" : secondaryField.getText(), alignment, accent, arrow,
				platformField == null ? "" : platformField.getText(), auto, routes).restrictedTo(style);
	}

	private int faceColor() {
		return switch (style) {
			case DIRECTION, LIFT, PSD -> 0xFF2C2F33;
			case WARNING -> 0xFFF2C230;
			case COMPOSITION -> 0xFF1D2733;
			case BUS_STOP, GERMAN_STATION -> 0xFFF2F2EE;
			case DUTCH_STATION, DUTCH_PLATFORM -> 0xFFF2BE18;
			default -> 0xFF1D375A;
		};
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
			final SignData data = current();
			preview = SignPanels.layout(data, TextSignBlockEntityRenderer.resolvePrimary(data, style, pos), style, status == null ? -1 : status.ordinal(), panelWidth(),
					panelHeight(), s -> textRenderer.getWidth(s));
		}
		final float scale = Math.min((body.w() - 4) / panelWidth(), previewHeight / panelHeight());
		EditorWidgets.drawPreview(context, textRenderer, preview, body.x() + (body.w() - Math.round(panelWidth() * scale)) / 2, body.y() + 2, panelWidth(),
				panelHeight(), scale, faceColor());
	}

	@Override
	public void removed() {
		if (sent) {
			return;
		}
		sent = true;
		final SignData data = current();
		if (!data.equals(initial)) {
			ClientPlayNetworking.send(ModPackets.UPDATE_SIGN, ModPackets.writeSign(pos, data));
		}
		if (look != null && (look != initialLook || wall != sign.getCachedState().get(NameSignBlock.WALL))) {
			ClientPlayNetworking.send(ModPackets.UPDATE_NAME_SIGN_LOOK, ModPackets.writeNameSignLook(pos, Registries.BLOCK.getId(look), wall));
		}
		if (status != null && status != initialStatus) {
			ClientPlayNetworking.send(ModPackets.UPDATE_LIFT_STATUS, ModPackets.writeLiftStatus(pos, status));
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
