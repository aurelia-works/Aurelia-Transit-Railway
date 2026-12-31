package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.HitResult;
import org.mtr.atr.mixin.OverlayMessageAccessor;
import org.mtr.aurelia.track.RailAdvice;
import org.mtr.aurelia.track.client.BrushToolsClient;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.ClientPlayerEntity;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.Entity;
import org.mtr.mapping.mapper.EntityHelper;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.item.ItemRailModifier;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.QueuedRenderLayer;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * What the player sees while aiming a rail connector at a place where no rail fits: a red line to the first node and, above
 * the hotbar, the reason and what to do ({@link RailAdvice}). Where a rail does fit on a free block it says how to lay it.
 */
public final class RailAdviceClient {

	private static final int RED = 0xFFFF5555;
	private static final long REPEAT_MILLIS = 1000;
	/** Longer than any frame worth playing: the preview has stopped, as after putting the connector away. */
	private static final long STOPPED_MILLIS = 500;

	@Nullable
	private static String shownFor;
	@Nullable
	private static Text shown;
	private static long shownMillis;
	private static long advisedMillis;

	private RailAdviceClient() {
	}

	/** Called while the game starts. */
	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (shown != null && System.currentTimeMillis() - advisedMillis > STOPPED_MILLIS) {
				clear();
			}
		});
		ServerLeft.register(RailAdviceClient::forget);
	}

	/** Says why no rail fits where the player is aiming, or how to lay the one that does. */
	public static void advise(ItemRailModifier item, @Nullable Rail rail, TransportMode transportMode, BlockState stateFirst, BlockPos posFirst, BlockState stateAimed, BlockPos posAimed, ClientWorld clientWorld, ClientPlayerEntity clientPlayerEntity) {
		advisedMillis = System.currentTimeMillis();
		if (posAimed.equals(posFirst) || !item.isRailConnector() || !BrushToolsClient.railAdvice()) {
			clear();
			return;
		}
		final boolean aimedIsNode = stateAimed.getBlock().data instanceof BlockNode;
		final boolean hasRoom = aimedIsNode || stateAimed.isAir() || clientWorld.getFluidState(posAimed).getFluid().data == org.mtr.mapping.holder.Fluids.getWaterMapped().data;
		final float angleAimed = aimedIsNode ? BlockNode.getAngle(stateAimed) : stateFirst.getBlock().data instanceof BlockNode.BlockContinuousMovementNode ? BlockNode.getAngle(stateFirst) : EntityHelper.getYaw(new Entity(clientPlayerEntity.data)) + 90;
		if (rail != null && hasRoom && (!aimedIsNode || ((BlockNode) stateAimed.getBlock().data).transportMode == transportMode)) {
			fits(aimedIsNode);
		} else {
			// everything the reason depends on: the connector, both blocks and places, the angles and what the preview found
			final String place = System.identityHashCode(item) + "/" + System.identityHashCode(stateFirst.getBlock().data) + "/" + System.identityHashCode(stateAimed.getBlock().data) + "/" + transportMode
					+ "/" + posFirst.asLong() + "/" + posAimed.asLong() + "/" + BlockNode.getAngle(stateFirst) + "/" + RailAdvice.angleKey(Init.blockPosToPosition(posFirst), Init.blockPosToPosition(posAimed), angleAimed)
					+ "/" + hasRoom + "/" + (rail == null);
			refused(posAimed, posFirst, place, () -> item.whyNot(rail, transportMode, stateFirst, posFirst, stateAimed, posAimed, angleAimed, hasRoom));
		}
	}

	/** {@code place} names the two ends and their angles: the reason is worked out again only when it changes. */
	private static void refused(BlockPos aimed, BlockPos first, String place, Supplier<Text> reason) {
		if (!aimingAtBlock()) {
			clear();
			return;
		}
		say(place, reason);
		MainRenderer.scheduleRender(QueuedRenderLayer.LINES, (graphicsHolder, offset) -> {
			for (int i = 0; i < 4; i++) {
				final double height = 0.1 + i * 0.03;
				graphicsHolder.drawLineInWorld(
						(float) (aimed.getX() + 0.5 - offset.getXMapped()), (float) (aimed.getY() + height - offset.getYMapped()), (float) (aimed.getZ() + 0.5 - offset.getZMapped()),
						(float) (first.getX() + 0.5 - offset.getXMapped()), (float) (first.getY() + height - offset.getYMapped()), (float) (first.getZ() + 0.5 - offset.getZMapped()),
						RED
				);
			}
		});
	}

	/** A rail fits: on a free block it is laid with sneak and right-click, which nothing else in the game says. */
	private static void fits(boolean aimedIsNode) {
		if (aimedIsNode || !aimingAtBlock()) {
			clear();
		} else {
			say("fits", () -> RailAdvice.text("lay_here", MinecraftClient.getInstance().options.sneakKey.getBoundKeyLocalizedText()).formatted(Formatting.WHITE));
		}
	}

	private static void say(String place, Supplier<Text> message) {
		final long millis = System.currentTimeMillis();
		final boolean changed = !place.equals(shownFor);
		if (changed) {
			shownFor = place;
			shown = message.get();
		}
		if (changed || millis - shownMillis >= REPEAT_MILLIS) {
			shownMillis = millis;
			MinecraftClient.getInstance().inGameHud.setOverlayMessage(shown, false);
		}
	}

	/** Takes the advice off the action bar, unless something else has been written there since. */
	private static void clear() {
		if (shown != null && ((OverlayMessageAccessor) MinecraftClient.getInstance().inGameHud).atr$overlayMessage() == shown) {
			MinecraftClient.getInstance().inGameHud.setOverlayMessage(Text.empty(), false);
		}
		forget();
	}

	private static void forget() {
		shown = null;
		shownFor = null;
	}

	private static boolean aimingAtBlock() {
		final HitResult hitResult = MinecraftClient.getInstance().crosshairTarget;
		return hitResult != null && hitResult.getType() == HitResult.Type.BLOCK;
	}
}
