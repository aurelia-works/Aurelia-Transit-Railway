package org.mtr.aurelia.line;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentState;
import org.mtr.atr.compat.Compat;
import org.mtr.aurelia.Operators;

/**
 * Saves {@link LineStyles} in the overworld's data folder ({@code atr_line_styles.dat}) and sends them to every player on
 * join and after each change. Set with {@code /atr_line_style <uk|eu|us|default> <line name>}, by operators and creative
 * players (the panel's builders); the panel may get a picker later.
 */
public final class LineStylesSync {

	public static final Identifier SYNC = new Identifier("mtr", "atr_line_styles");
	private static final String FILE = "atr_line_styles";

	private LineStylesSync() {
	}

	public static void registerServer() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.getPlayer(), state(server).styles));
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("atr_line_style").requires(Operators::isOperatorOrCreativeSource)
				.then(CommandManager.argument("style", StringArgumentType.word())
						.suggests((context, builder) -> {
							for (final LineStyle style : LineStyle.values()) {
								builder.suggest(style.id);
							}
							builder.suggest("default");
							return builder.buildFuture();
						})
						.then(CommandManager.argument("line", StringArgumentType.greedyString()).executes(LineStylesSync::set))));
	}

	private static int set(CommandContext<ServerCommandSource> context) {
		final String styleId = StringArgumentType.getString(context, "style");
		final LineStyle style = LineStyle.byId(styleId);
		if (style == null && !"default".equalsIgnoreCase(styleId)) {
			context.getSource().sendError(Text.translatable("command.aurelia.line_style.unknown", styleId));
			return 0;
		}
		final String line = LineStyles.key(StringArgumentType.getString(context, "line"));
		if (line.isEmpty()) {
			return 0;
		}
		final MinecraftServer server = context.getSource().getServer();
		final State state = state(server);
		if (state.styles.set(line, style)) {
			state.markDirty();
			server.getPlayerManager().getPlayerList().forEach(each -> send(each, state.styles));
		}
		context.getSource().sendFeedback(() -> style == null ? Text.translatable("command.aurelia.line_style.cleared", line)
				: Text.translatable("command.aurelia.line_style.set", line, style.id), false);
		return 1;
	}

	private static void send(ServerPlayerEntity player, LineStyles styles) {
		final PacketByteBuf buf = PacketByteBufs.create();
		styles.write(buf);
		ServerPlayNetworking.send(player, SYNC, buf);
	}

	private static State state(MinecraftServer server) {
		return Compat.getOrCreate(server.getOverworld().getPersistentStateManager(), nbt -> new State(LineStyles.fromNbt(nbt)), () -> new State(new LineStyles()), FILE);
	}

	private static final class State extends PersistentState {

		private final LineStyles styles;

		private State(LineStyles styles) {
			this.styles = styles;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt) {
			return styles.toNbt(nbt);
		}
	}
}
