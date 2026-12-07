package org.mtr.mod.passenger;

import org.mtr.aurelia.Operators;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Operator-only demo for the passenger network: {@code /atr_passengers demo [count]} turns passengers on, fills the
 * nearest MTR platform with waiting people, and sends the counts to every client; {@code /atr_passengers clear} removes
 * them and turns passengers off again. It uses the same {@link PassengerNetwork} and {@link PassengerService} the game
 * uses, not a separate fake renderer. {@code /atr_lines}, open to everyone, lists each line's last hour.
 */
final class PassengerCommand {

	private PassengerCommand() {
	}

	static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("atr_passengers").requires(source -> Operators.isOperatorOrCreativeSource(source))
				.then(CommandManager.literal("demo")
						.executes(context -> demo(context, 20))
						.then(CommandManager.argument("count", IntegerArgumentType.integer(1, 60))
								.executes(context -> demo(context, IntegerArgumentType.getInteger(context, "count")))))
				.then(CommandManager.literal("clear").executes(PassengerCommand::clear)));
		// Anyone may read the numbers; they change nothing.
		dispatcher.register(CommandManager.literal("atr_lines").executes(PassengerCommand::lines));
	}

	/** Each line's last hour: riders, how full, how late. The busiest ten, so chat stays readable. */
	private static int lines(CommandContext<ServerCommandSource> context) {
		final List<LineStats.Line> lines = PassengerService.lines(context.getSource().getWorld());
		if (lines.isEmpty()) {
			context.getSource().sendFeedback(() -> Text.literal("No line numbers yet. Passengers need to be on, with trains running, for a minute or two.").formatted(Formatting.GRAY), false);
			return 0;
		}
		context.getSource().sendFeedback(() -> Text.literal("Lines in the last hour: riders, how full, average delay").formatted(Formatting.GOLD), false);
		for (final LineStats.Line line : lines.subList(0, Math.min(10, lines.size()))) {
			final String delay = line.averageDelaySeconds() < 60 ? "on time" : line.averageDelaySeconds() / 60 + " min late";
			final String text = (line.name().isEmpty() ? "Unnamed line" : line.name()) + ": " + line.riders() + " riders, " + line.fullPercent() + "% full, " + delay;
			context.getSource().sendFeedback(() -> Text.literal(text), false);
		}
		return lines.size();
	}

	private static int demo(CommandContext<ServerCommandSource> context, int count) {
		final ServerPlayerEntity player = context.getSource().getPlayer();
		if (player == null) {
			error(context, "Run this as a player standing near an MTR platform.");
			return 0;
		}
		PassengerService.demo(player.getServer(), player.getServerWorld(), player.getBlockPos(), count, player);
		return count;
	}

	private static int clear(CommandContext<ServerCommandSource> context) {
		final ServerPlayerEntity player = context.getSource().getPlayer();
		if (player == null) {
			error(context, "Run this as a player.");
			return 0;
		}
		PassengerService.clearDemo(player.getServer(), player.getServerWorld(), player);
		return 1;
	}

	private static void error(CommandContext<ServerCommandSource> context, String message) {
		context.getSource().sendError(Text.literal(message).formatted(Formatting.RED));
	}
}
