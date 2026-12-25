package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.Rail;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.ClientPlayerEntity;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateData;
import org.mtr.mod.packet.PacketUpdateLastRailStyles;
import org.mtr.mod.screen.RailModifierScreen;
import org.mtr.mod.screen.RailStyleSelectorScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** One rail: how it looks and how it climbs, set beside the rail so the change is seen on it. */
public final class RailCurveScreen extends AureliaFrame {

	@Nullable
	private final Rail rail;
	private final double maxRadius;
	private final TextFieldWidget exact;
	private Rail.Shape shape = Rail.Shape.QUADRATIC;
	private double radius;
	private boolean writing;

	public RailCurveScreen(RailModifierScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.rail.title"), parent);
		rail = mtrScreen.atr$rail();
		maxRadius = rail == null ? 0 : rail.railMath.getMaxVerticalRadius();
		if (rail != null) {
			shape = rail.railMath.getShape();
			radius = rail.railMath.getVerticalRadius();
		}
		exact = EditorRows.field(String.valueOf(radius), 12, text -> text.matches("[\\d.]*"), text -> {
			if (!writing) {
				try {
					radius = clamp(Double.parseDouble(text));
					send();
				} catch (NumberFormatException ignored) {
				}
			}
		});
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected boolean docked() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.rail.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		if (rail == null) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.block.rail.gone")).colour(AureliaPalette.DANGER));
		} else {
			rows.add(Option.action("gui.aurelia.block.rail.styles", () -> MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(RailStyleSelectorScreen.create(rail)))).primary());
			rows.add(Option.action("gui.mtr.flip_styles", this::flip).help("gui.aurelia.block.rail.flip.help"));
			rows.add(Option.heading("gui.aurelia.block.rail.slope"));
			rows.add(Option.segments("gui.aurelia.block.rail.shape",
					List.of(Text.translatable("gui.mtr.rail_shape_quadratic"), Text.translatable("gui.mtr.rail_shape_two_radii")),
					() -> shape == Rail.Shape.QUADRATIC ? 0 : 1, pick -> {
				shape = pick == 0 ? Rail.Shape.QUADRATIC : Rail.Shape.TWO_RADII;
				send();
				clearAndInit();
			}).help("gui.aurelia.block.rail.shape.help"));
			if (shape != Rail.Shape.QUADRATIC) {
				rows.add(Option.slider(0, maxRadius, 0.1, () -> radius, value -> {
					radius = clamp(value);
					write();
				}, value -> Text.translatable("gui.aurelia.block.rail.radius", String.valueOf(Utilities.round(value, 1)))).released(this::send).help("gui.aurelia.block.rail.radius.help"));
				rows.add(EditorRows.row("gui.aurelia.block.rail.exact", exact).help("gui.aurelia.block.rail.radius.help"));
			}
		}
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	private double clamp(double value) {
		return Utilities.clamp(Utilities.round(value, 2), 0, maxRadius);
	}

	private void write() {
		writing = true;
		exact.setText(String.valueOf(radius));
		writing = false;
	}

	private void send() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getInstance()).addRail(Rail.copy(rail, shape, radius))));
	}

	/** Turns one-way styles around, as MTR's button does, and closes. */
	private void flip() {
		final ObjectArrayList<String> styles = rail.getStyles().stream()
				.map(style -> style.endsWith("_1") || style.endsWith("_2") ? style.substring(0, style.length() - 1) + (style.endsWith("_1") ? "2" : "1") : style)
				.collect(Collectors.toCollection(ObjectArrayList::new));
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getInstance()).addRail(Rail.copy(rail, styles))));
		final ClientPlayerEntity player = MinecraftClient.getInstance().getPlayerMapped();
		if (player != null) {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateLastRailStyles(player.getUuid(), rail.getTransportMode(), styles));
		}
		client.setScreen(null);
	}
}
