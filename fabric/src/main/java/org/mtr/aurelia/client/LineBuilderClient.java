package org.mtr.aurelia.client;

import com.aureliatransit.architecture.client.WrenchSettings;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.world.BlockStateResolver;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LineBuilder;
import org.mtr.aurelia.linebuilder.LineBuilderItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * The line builder in the player's hand: tells the server where they look, and writes the stop's name, a hint the first time and
 * what a click does. The hologram itself comes the way every planned station does.
 */
public final class LineBuilderClient {

	/** How far off a place can be clicked. */
	private static final double REACH = 128;
	private static final int LOOK_TICKS = 4;
	/** The same look is sent again this often, as the world may have changed. */
	private static final int REPEAT_TICKS = 30;
	/** What the server says stays this long before the line about the click comes back. */
	private static final int SAY_TICKS = 70;
	private static final float TITLE_SCALE = 0.0055F;
	/** Above the action bar's line. */
	private static final int HINT_UP = 88;

	private static boolean holding;
	@Nullable
	private static BlockPos looked;
	private static Heading heading = Heading.NORTH;
	private static int ticks;
	private static int lastLook;
	private static int sayUntil;
	@Nullable
	private static LineBuilder.View view;

	private LineBuilderClient() {
	}

	public static void register() {
		LineBuilderItem.use = LineBuilderClient::use;
		ClientPlayNetworking.registerGlobalReceiver(LineBuilder.VIEW, (client, handler, buf, response) -> {
			final LineBuilder.Said said = buf.readEnumConstant(LineBuilder.Said.class);
			final LineBuilder.View read = said == LineBuilder.Said.VIEW ? LineBuilder.View.read(buf) : null;
			final Text text = said == LineBuilder.Said.TEXT ? buf.readText() : null;
			client.execute(() -> {
				if (text != null) {
					sayUntil = ticks + SAY_TICKS;
					client.inGameHud.setOverlayMessage(text, false);
				} else {
					view = read;
				}
			});
		});
		ClientTickEvents.END_CLIENT_TICK.register(LineBuilderClient::tick);
		// after the hologram, so that it never lies over the name
		WorldRenderEvents.LAST.register(LineBuilderClient::render);
		HudRenderCallback.EVENT.register((context, tickDelta) -> hint(context));
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> {
			if (!holds(player)) {
				return false;
			}
			if (clicks > 0) {
				command(LineBuilder.Command.FINISH);
			}
			return true;
		});
		ServerLeft.register(() -> {
			holding = false;
			looked = null;
			view = null;
		});
	}

	private static boolean holds(@Nullable ClientPlayerEntity player) {
		return player != null && (player.getMainHandStack().getItem() instanceof LineBuilderItem || player.getOffHandStack().getItem() instanceof LineBuilderItem);
	}

	private static void tick(MinecraftClient client) {
		ticks++;
		final ClientPlayerEntity player = client.player;
		if (!holds(player)) {
			if (holding) {
				holding = false;
				looked = null;
				view = null;
				command(LineBuilder.Command.AWAY);
			}
			return;
		}
		if (view != null && ticks >= sayUntil && ticks % 10 == 0) {
			client.inGameHud.setOverlayMessage(view.text(), false);
		}
		if (ticks % LOOK_TICKS != 0 || !ClientPlayNetworking.canSend(LineBuilder.LOOK)) {
			return;
		}
		final BlockPos pos = aimed(player);
		final Heading facing = BlockStateResolver.heading(player.getHorizontalFacing());
		final boolean moved = !holding || (pos == null ? looked != null : looked == null || !pos.isWithinDistance(looked, 2) || heading != facing);
		if (moved || ticks - lastLook >= REPEAT_TICKS) {
			holding = true;
			if (moved) {
				looked = pos;
				heading = facing;
			}
			lastLook = ticks;
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeBoolean(looked != null);
			if (looked != null) {
				buf.writeBlockPos(looked);
			}
			buf.writeEnumConstant(heading);
			ClientPlayNetworking.send(LineBuilder.LOOK, buf);
		}
	}

	@Nullable
	private static BlockPos aimed(ClientPlayerEntity player) {
		return player.raycast(REACH, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
	}

	/** A right-click: builds what the hologram shows, which stands where the player looked last. */
	private static void use(boolean sneaking) {
		if (sneaking) {
			command(LineBuilder.Command.UNDO);
			return;
		}
		if (looked == null || !ClientPlayNetworking.canSend(LineBuilder.CLICK)) {
			return;
		}
		if (view != null && view.works()) {
			WrenchSettings.lineHintDone(view.stage().ordinal());
		}
		final List<LineStarter.Train> trains = LineStarterClient.trains();
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(looked);
		buf.writeEnumConstant(heading);
		LineStarter.writeTrains(buf, trains);
		ClientPlayNetworking.send(LineBuilder.CLICK, buf);
	}

	private static void command(LineBuilder.Command command) {
		if (ClientPlayNetworking.canSend(LineBuilder.COMMAND)) {
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeEnumConstant(command);
			ClientPlayNetworking.send(LineBuilder.COMMAND, buf);
		}
	}

	/** Until the player has done it once, what to do; right above the line that says what a click does. */
	private static void hint(DrawContext context) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (view == null || !holding || !WrenchSettings.lineLabels() || !WrenchSettings.lineHint(view.stage().ordinal()) || client.options.hudHidden || client.currentScreen != null) {
			return;
		}
		final Text text = Text.translatable("hint.aurelia_transit_architecture.line_builder." + view.stage().name().toLowerCase(Locale.ROOT));
		final int width = client.textRenderer.getWidth(text);
		final int x = (context.getScaledWindowWidth() - width) / 2;
		final int y = context.getScaledWindowHeight() - HINT_UP;
		context.fill(x - 4, y - 3, x + width + 4, y + 11, 0x90000000);
		context.drawText(client.textRenderer, text, x, y, 0xFFFFFFFF, false);
	}

	/** The stop's name, clear above the hologram and the same size at any distance. */
	private static void render(WorldRenderContext context) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (view == null || !holding || !WrenchSettings.lineLabels() || client.options.hudHidden) {
			return;
		}
		final VertexConsumerProvider.Immediate consumers = client.getBufferBuilders().getEntityVertexConsumers();
		final Vec3d offset = Vec3d.ofCenter(view.anchor()).subtract(context.camera().getPos());
		final float distance = (float) Math.max(6, offset.length());
		final MatrixStack matrices = context.matrixStack();
		matrices.push();
		matrices.translate(offset.x, offset.y, offset.z);
		matrices.multiply(context.camera().getRotation());
		line(matrices, consumers, client.textRenderer, view.title(), distance * TITLE_SCALE, -22);
		matrices.pop();
	}

	private static void line(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, TextRenderer font, Text text, float scale, float y) {
		matrices.push();
		matrices.scale(-scale, -scale, scale);
		final float x = -font.getWidth(text) / 2F;
		// the letters after the board behind them: drawn together, the board greys them
		font.draw(text, x, y, 0x10FFFFFF, false, matrices.peek().getPositionMatrix(), consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0x90000000, LightmapTextureManager.MAX_LIGHT_COORDINATE);
		consumers.draw();
		font.draw(text, x, y, 0xFFFFFFFF, false, matrices.peek().getPositionMatrix(), consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0, LightmapTextureManager.MAX_LIGHT_COORDINATE);
		consumers.draw();
		matrices.pop();
	}
}
