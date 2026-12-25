package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.map.PlacePicture;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.speed.SpeedAudit;

import java.util.List;
import java.util.Locale;

/**
 * Read-only rail speed check of the rails around the player (MTR only sends rails within render distance to the
 * client): slow spots between faster rails, and curves set faster than is comfortable. Changes nothing; Jump takes
 * the player to the rail to fix it with MTR's own tools.
 */
public final class SpeedAuditScreen extends AureliaListFrame<SpeedAudit.Finding> {

	private List<SpeedAudit.Finding> findings = List.of();
	private int railCount;
	private PlacePicture picture;
	private AureliaButton go;

	public SpeedAuditScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.speed.title"), parent);
		scan();
	}

	private void scan() {
		final List<SpeedAudit.Rail> rails = MtrBridge.loadedRails();
		railCount = rails.size();
		findings = SpeedAudit.audit(rails);
	}

	@Override
	protected List<PickList.Row<SpeedAudit.Finding>> rows() {
		return findings.stream().map(finding -> {
			final SpeedAudit.Rail rail = finding.rail();
			final boolean slow = finding.kind() == SpeedAudit.Kind.SLOW_SPOT;
			return new PickList.Row<>(finding,
					slow ? Text.translatable("gui.aurelia.speed.slow_row", finding.limit(), finding.expected()) : Text.translatable("gui.aurelia.speed.curve_row", finding.limit(), Math.round(rail.radius())),
					Text.literal(String.format(Locale.ROOT, "%d, %d, %d", Math.round(rail.x()), Math.round(rail.y()), Math.round(rail.z()))),
					0, slow ? PickList.State.FAULT : PickList.State.WARNING);
		}).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable(railCount == 0 ? "gui.aurelia.speed.no_rails" : "gui.aurelia.speed.clean");
	}

	@Override
	protected Text pickText() {
		return Text.translatable(findings.isEmpty() ? "gui.aurelia.speed.again" : "gui.aurelia.speed.help");
	}

	@Override
	protected SpeedAudit.Finding pickAtStart() {
		return findings.isEmpty() ? null : findings.get(0);
	}

	@Override
	protected List<Option> options(SpeedAudit.Finding finding) {
		final boolean slow = finding.kind() == SpeedAudit.Kind.SLOW_SPOT;
		return List.of(Option.info(() -> Text.translatable(slow ? "gui.aurelia.speed.slow_detail" : "gui.aurelia.speed.curve_detail")));
	}

	@Override
	protected int detailTop(Box detail) {
		return PlacePicture.room(detail);
	}

	@Override
	protected void buildDetail(Box top) {
		picture = new PlacePicture(top);
	}

	/** Where the rail is, drawn over the map in the colour of its fault, with its limit on a sign and the speed it should have beside that. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		go.active = picked != null && canTeleport();
		if (picked == null) {
			picture.drawHere(context);
			return;
		}
		final SpeedAudit.Rail rail = picked.rail();
		final boolean slow = picked.kind() == SpeedAudit.Kind.SLOW_SPOT;
		final int colour = slow ? AureliaPalette.DANGER : AureliaPalette.CAUTION;
		final double[] from = node(rail.nodeA());
		final double[] to = node(rail.nodeB());
		picture.draw(context, rail.x(), rail.z(), 2.5 * Math.hypot(to[0] - from[0], to[1] - from[1]));
		picture.line(context, from[0], from[1], rail.x(), rail.z(), to[0], to[1], colour);
		picture.sign(context, rail.x(), rail.z(), Long.toString(picked.limit()), colour);
		picture.value(context, Text.literal(picked.limit() + " km/h"), colour, Text.translatable(slow ? "gui.aurelia.speed.beside" : "gui.aurelia.speed.comfortable", picked.expected()),
				slow ? Text.empty() : Text.translatable("gui.aurelia.speed.radius", Math.round(rail.radius())));
	}

	/** The x and z of a rail's end, in the middle of its block. */
	private static double[] node(String key) {
		final String[] parts = key.split(",");
		return new double[]{Double.parseDouble(parts[0]) + 0.5, Double.parseDouble(parts[2]) + 0.5};
	}

	@Override
	protected void buildFooter() {
		go = foot(Text.translatable("gui.aurelia.jump.go"), true, () -> jump(picked.rail()));
		go.setTooltip(Tooltip.of(Text.translatable(canTeleport() ? "gui.aurelia.speed.jump.tooltip" : "gui.aurelia.jump.no_permission")));
		foot(Text.translatable("gui.aurelia.speed.again_button"), false, () -> {
			scan();
			pick(findings.contains(picked) ? picked : pickAtStart());
		});
	}

	private boolean canTeleport() {
		return ClientOperators.isOperator(client);
	}

	private void jump(SpeedAudit.Rail rail) {
		if (canTeleport()) {
			client.player.networkHandler.sendCommand(String.format(Locale.ROOT, "atr_jump %.1f %.1f %.1f", rail.x(), rail.y() + 1, rail.z()));
			client.setScreen(null);
		}
	}

	@Override
	protected Text hint() {
		final long slow = findings.stream().filter(finding -> finding.kind() == SpeedAudit.Kind.SLOW_SPOT).count();
		return Text.translatable("gui.aurelia.speed.summary", railCount, slow, findings.size() - slow);
	}
}
