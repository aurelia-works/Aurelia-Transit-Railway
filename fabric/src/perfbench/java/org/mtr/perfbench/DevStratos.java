package org.mtr.perfbench;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.argument.EntityAnchorArgumentType;
import net.minecraft.util.math.Vec3d;
import org.mtr.aurelia.road.fabric.client.editor.StratosEditorClient;
import org.mtr.aurelia.road.fabric.client.tool.StratosTools;
import org.mtr.aurelia.road.tool.Target;
import org.mtr.aurelia.road.tool.ToolInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Optional;

/**
 * Dev runs only (with {@code ata.devScreenshots}): drives the Stratos road tools the way a player's clicks do, so a script
 * can build real roads in the dev game. Each file dropped into {@code <run dir>/stratos-requests/} holds one step per line,
 * run one per tick: {@code select <tool id>} takes a tool in hand ({@code roads.straight}, {@code roads.curve},
 * {@code roads.junction}), {@code layout <profile id>} picks the road layout, {@code look <x> <y> <z>} turns the player to aim at that block
 * (the tools aim with the camera each tick), {@code aim <x> <y> <z> [yaw]} moves the aim,
 * {@code use <x> <y> <z> [yaw]} and
 * {@code attack <x> <y> <z> [yaw]} click a block with the tool, {@code adjust <key>} presses a shape or radius key
 * ({@code SHAPE}, {@code RADIUS_UP}, ...), {@code choose <choice>} answers its question,
 * {@code task <TASK>} runs a hub task ({@code DRIVE_RIGHT}, {@code DRIVE_LEFT}), {@code undo} and {@code redo} press them,
 * {@code leave} puts the tool away and {@code wait <ticks>} pauses. Every step is logged. Never part of the release jar.
 */
public final class DevStratos implements ClientModInitializer {

	private static final Logger LOGGER = LoggerFactory.getLogger("DevStratos");
	private static final ArrayDeque<String> steps = new ArrayDeque<>();
	private static int wait;

	@Override
	public void onInitializeClient() {
		if (!DevScreenshots.ACTIVE) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(DevStratos::tick);
		StratosEditorClient.addMessageListener(message -> LOGGER.info("message: {}", message));
	}

	private static void tick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		if (steps.isEmpty()) {
			final File[] requests = new File(client.runDirectory, "stratos-requests").listFiles(File::isFile);
			if (requests == null || requests.length == 0) {
				return;
			}
			Arrays.sort(requests);
			try {
				steps.addAll(Files.readAllLines(requests[0].toPath(), StandardCharsets.UTF_8));
			} catch (IOException e) {
				LOGGER.warn("unreadable request {}", requests[0], e);
			}
			requests[0].delete();
		}
		if (wait > 0) {
			wait--;
			return;
		}
		final String line = steps.poll();
		if (line == null || line.isBlank()) {
			return;
		}
		final String[] word = line.trim().split("\\s+");
		LOGGER.info("step: {}", line.trim());
		switch (word[0]) {
			case "select" -> StratosTools.select(word[1]);
			case "layout" -> StratosTools.chooseLayout(word[1]);
			case "look" -> look(client, word);
			case "aim" -> StratosTools.session().input(new ToolInput.Aim(target(word), yaw(word)));
			case "use" -> LOGGER.info("use taken: {}", StratosTools.session().input(new ToolInput.Use(target(word), yaw(word))));
			case "attack" -> LOGGER.info("attack taken: {}", StratosTools.session().input(new ToolInput.Attack(target(word), yaw(word))));
			case "adjust" -> LOGGER.info("adjust taken: {}", StratosTools.session().input(new ToolInput.Adjust(ToolInput.Adjustment.valueOf(word[1]))));
			case "choose" -> LOGGER.info("choose taken: {}", StratosTools.session().input(new ToolInput.Choose(word[1])));
			case "task" -> LOGGER.info("task sent: {}", StratosEditorClient.task(word[1]));
			case "undo" -> LOGGER.info("undo sent: {}", StratosEditorClient.undo());
			case "redo" -> LOGGER.info("redo sent: {}", StratosEditorClient.redo());
			case "leave" -> StratosTools.session().leave();
			case "wait" -> wait = Integer.parseInt(word[1]);
			default -> LOGGER.warn("unknown step: {}", line);
		}
	}

	/** Turns the player to look at the top of block {@code x y z}, as the tools aim with the camera every tick. */
	private static void look(MinecraftClient client, String[] word) {
		client.player.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES,
				new Vec3d(Integer.parseInt(word[1]) + 0.5, Integer.parseInt(word[2]) + 1, Integer.parseInt(word[3]) + 0.5));
	}

	private static Optional<Target> target(String[] word) {
		return Optional.of(new Target(Integer.parseInt(word[1]), Integer.parseInt(word[2]), Integer.parseInt(word[3]), 4));
	}

	private static float yaw(String[] word) {
		return word.length > 4 ? Float.parseFloat(word[4]) : 0F;
	}
}
