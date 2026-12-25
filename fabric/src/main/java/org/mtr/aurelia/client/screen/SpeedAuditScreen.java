package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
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
		return List.of(
				Option.action("gui.aurelia.jump.go", () -> jump(finding.rail())).primary()
						.help(() -> Text.translatable(canTeleport() ? "gui.aurelia.speed.jump.tooltip" : "gui.aurelia.jump.no_permission")).enabled(this::canTeleport),
				Option.info(() -> slow ? Text.translatable("gui.aurelia.speed.slow_detail", finding.limit(), finding.expected())
						: Text.translatable("gui.aurelia.speed.curve_detail", Math.round(finding.rail().radius()), finding.limit(), finding.expected())));
	}

	@Override
	protected void buildFooter() {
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
