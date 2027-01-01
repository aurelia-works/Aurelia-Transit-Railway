package org.mtr.mod.gametest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import org.mtr.mapping.holder.World;
import org.mtr.mod.entity.EntityRendering;

/**
 * The entity ATR draws trains with lives on the client only. With a number from Minecraft's own counter it took the place of the
 * player or animal to which a dedicated server had given the same number, and two players on one server could not see each other.
 */
public final class RenderingEntityGameTests implements FabricGameTest {

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void neverTakesANumberAServerGivesOut(TestContext context) {
		final int id = new EntityRendering(new World(context.getWorld())).getId();
		if (id >= 0) {
			throw new GameTestException("The rendering entity has number " + id + ", which a server also gives to players and animals");
		}
		context.complete();
	}
}
