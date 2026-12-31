package org.mtr.aurelia.linebuilder;

import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Builds a running railway, a click for each stop ({@link LineBuilder}). The client sends the click itself, as it looks much
 * further than a hand reaches.
 */
public final class LineBuilderItem extends Item {

	private static final String TIP = "tooltip.aurelia_transit_architecture.line_builder.";
	/** Set by the client: a use of the tool, sneaking or not. */
	public static java.util.function.Consumer<Boolean> use = sneaking -> {
	};

	public LineBuilderItem(Settings settings) {
		super(settings);
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext context) {
		if (context.getWorld().isClient && context.getPlayer() != null) {
			use.accept(context.getPlayer().isSneaking());
		}
		return ActionResult.success(context.getWorld().isClient);
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
		if (world.isClient) {
			use.accept(player.isSneaking());
		}
		return TypedActionResult.success(player.getStackInHand(hand), world.isClient);
	}

	@Override
	public boolean canMine(BlockState state, World world, BlockPos pos, PlayerEntity miner) {
		return false;
	}

	@Override
	public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable(TIP + "build").formatted(Formatting.GRAY));
		tooltip.add(Text.translatable(TIP + "undo").formatted(Formatting.GRAY));
		tooltip.add(Text.translatable(TIP + "finish").formatted(Formatting.GRAY));
	}
}
