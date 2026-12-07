package org.mtr.aurelia.road.fabric.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.mtr.aurelia.road.road.signal.SignalTiming;

/**
 * What a traffic signal controller keeps and does (traffic lights brief). It keeps only what the road planned
 * ({@code heads}: x, y, z offsets from it and a role each, {@link SignalTiming.Role}; {@code plan}: its timing,
 * {@link SignalTiming#plan}), so its saved data is exactly the plan's and a rebuild, undo or redo of the road sees it
 * unchanged. Where it is in its cycle comes from the world's time and its position, so nothing else is saved.
 * <p>
 * It sets its heads when a stage ends and every {@link #REFRESH} ticks (a head put back by an undo shows red until then),
 * changing only heads that show something else, in loaded chunks, and only where the block is still the head it placed.
 */
public class SignalControllerBlockEntity extends BlockEntity {
    /** Ticks between checks of every head, besides each change of stage. */
    static final int REFRESH = 40;
    private int[] heads = new int[0];
    private int plan;
    private long nextChange;

    public SignalControllerBlockEntity(BlockPos pos, BlockState state) {
        super(StratosBlocks.SIGNAL_CONTROLLER_ENTITY, pos, state);
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        this.heads = nbt.getIntArray("heads");
        this.plan = nbt.getInt("plan");
        this.nextChange = 0;
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.putIntArray("heads", this.heads);
        nbt.putInt("plan", this.plan);
    }

    void tick(World world) {
        long now = world.getTime();
        if (this.heads.length < 4 || now < this.nextChange && now % REFRESH != 0) {
            return;
        }
        SignalTiming timing = SignalTiming.ofPlan(this.plan);
        BlockPos at = getPos();
        long tick = now + timing.offset(at.getX(), at.getY(), at.getZ());
        this.nextChange = now + timing.untilChange(tick);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int i = 0; i + 3 < this.heads.length; i += 4) {
            pos.set(at.getX() + this.heads[i], at.getY() + this.heads[i + 1], at.getZ() + this.heads[i + 2]);
            if (!world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
                continue;
            }
            int roleIndex = this.heads[i + 3];
            if (roleIndex < 0 || roleIndex >= SignalTiming.Role.values().length) {
                continue;
            }
            SignalTiming.Role role = SignalTiming.Role.of(roleIndex);
            BlockState state = world.getBlockState(pos);
            BlockState shown = shown(state, role, timing.property(role, tick));
            if (shown != null && shown != state) {
                world.setBlockState(pos, shown, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
        }
    }

    /** {@code state} showing {@code value}, or null where it isn't a head of {@code role}'s kind. */
    private static BlockState shown(BlockState state, SignalTiming.Role role, String value) {
        return switch (role) {
            case MAIN, SIDE, EXIT -> state.getBlock() instanceof TrafficSignalBlock
                    ? state.with(SignalParts.VEHICLE_ASPECT, SignalParts.VehicleAspect.valueOf(value.toUpperCase(java.util.Locale.ROOT))) : null;
            case PEDESTRIAN -> state.getBlock() instanceof PedestrianSignalBlock
                    ? state.with(SignalParts.WALK_ASPECT, SignalParts.WalkAspect.valueOf(value.toUpperCase(java.util.Locale.ROOT))) : null;
            case BUTTON -> state.getBlock() instanceof PushButtonBlock ? state.with(PushButtonBlock.WAIT, Boolean.parseBoolean(value)) : null;
        };
    }
}
