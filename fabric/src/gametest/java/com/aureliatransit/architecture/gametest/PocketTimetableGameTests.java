package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.registry.ModItems;
import com.aureliatransit.architecture.timetable.PocketSheet;
import com.aureliatransit.architecture.timetable.PocketTimetableItem;
import com.aureliatransit.architecture.timetable.PocketTimetableNetworking;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.List;

/** Anyone could send the print packet over and over and have an item for each. */
public class PocketTimetableGameTests implements FabricGameTest {

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void printingCannotBeSpammedForItems(TestContext context) {
		final ServerPlayerEntity player = GameTestPlayers.join(context, GameMode.SURVIVAL, context.getAbsolutePos(new BlockPos(2, 2, 2)));
		player.getInventory().selectedSlot = 0;
		player.getInventory().setStack(0, new ItemStack(Items.DIRT));
		context.runAtTick(1, () -> {
			for (int i = 0; i < 5; i++) {
				print(player, "First");
			}
		});
		context.runAtTick(3, () -> require(sheets(player) == 1, "five print packets at once gave " + sheets(player) + " sheets"));
		context.runAtTick(110, () -> print(player, "Second"));
		context.runAtTick(112, () -> {
			require(sheets(player) == 2, "printing again later gave " + sheets(player) + " sheets in all");
			player.getInventory().setStack(0, PocketTimetableItem.printed(sheet("Old")));
			print(player, "Rewritten");
		});
		context.runAtTick(114, () -> {
			require(PocketTimetableItem.read(player.getMainHandStack()).title().equals("Rewritten"), "the sheet in hand was not rewritten straight away");
			GameTestPlayers.leave(player);
			context.complete();
		});
	}

	private static PocketSheet.Sheet sheet(String title) {
		return new PocketSheet.Sheet(title, PocketSheet.Kind.TIMETABLE, List.of("12:00"));
	}

	private static void print(ServerPlayerEntity player, String title) {
		GameTestPlayers.send(player, PocketTimetableNetworking.PRINT, PocketTimetableNetworking.write(sheet(title)));
	}

	private static int sheets(ServerPlayerEntity player) {
		int count = 0;
		for (int i = 0; i < player.getInventory().size(); i++) {
			if (player.getInventory().getStack(i).isOf(ModItems.POCKET_TIMETABLE)) {
				count++;
			}
		}
		return count;
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}
}
