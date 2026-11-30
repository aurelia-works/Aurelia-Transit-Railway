package org.mtr.aurelia.road.road;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.mtr.aurelia.road.geom.Heading;
import org.mtr.aurelia.road.geom.Vec2;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.road.palette.Family;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.palette.PaletteRole;
import org.mtr.aurelia.road.road.palette.SignSet;

/**
 * Road signs at a road's open ends (Jah 2026-11-30): the speed limit of the road's hidden MTR track (its own speed, or
 * its group's) as the palette posts it, or the palette's sign for the road's group (the UK motorway sign), on a short
 * pole on the footway at the near side of the traffic entering the road there, facing it.
 * <ul>
 *   <li>An end that runs on into a road of the same layout (its dashes carry on from it, {@link RoadJoins#dashes}) gets
 *       none: the limit doesn't change there.</li>
 *   <li>Only where the road has a footway: a road without one has nowhere its own to stand a pole.</li>
 *   <li>Everything it needs is in the road's parameters and palette, so a road plans the same signs every time.</li>
 * </ul>
 */
public final class RoadSigns {
    /** Blocks of pole under the sign: its face about 2 m up, as UK and US signs stand beside a footway. */
    public static final int POLES = 2;
    /** How far into the road from its end the sign stands, in blocks. */
    static final int INSET = 2;

    private RoadSigns() {
    }

    /** {@code plan} with the signs of the road {@code params} describes; unchanged without signs, a sign set or a sign for its group. */
    public static BlockPlan add(BlockPlan plan, RoadPlanParams params, RoadProfile profile, Palette palette) {
        if (!params.signs() || palette.signs().isEmpty() || params.ends().size() < 2) {
            return plan;
        }
        SignSet set = palette.signs().get();
        Optional<String> sign = set.sign(profile.group(), params.speedOr(profile.group().trackSpeed()));
        Optional<Family> footway = palette.family(PaletteRole.FOOTWAY);
        if (sign.isEmpty() || footway.isEmpty()) {
            return plan;
        }
        String footwayBlock = blockId(footway.get().full());
        Map<Long, BlockPlan.Block> tops = new HashMap<>();
        for (BlockPlan.Block block : plan.blocks()) {
            if (!block.state().startsWith("minecraft:air")) {
                tops.merge(key(block.x(), block.z()), block, (a, b) -> a.y() >= b.y() ? a : b);
            }
        }
        boolean left = params.drivingSide() == RoadPlanParams.DrivingSide.LHT;
        RoadPlanParams.End start = params.ends().get(0);
        RoadPlanParams.End end = params.ends().get(params.ends().size() - 1);
        Map<Long, BlockPlan.Block> placed = new LinkedHashMap<>();
        RoadPlanParams.Dashes dashes = params.dashes();
        boolean startJoined = dashes.at() == RoadPlanParams.Dashes.Anchor.START && !dashes.equals(RoadPlanParams.Dashes.FROM_START);
        boolean endJoined = dashes.at() == RoadPlanParams.Dashes.Anchor.END;
        if (!startJoined) {
            stand(placed, tops, start, start.heading(), left, profile.width(), footwayBlock, set.pole(), sign.get());
        }
        if (!endJoined) {
            stand(placed, tops, end, end.heading().opposite(), left, profile.width(), footwayBlock, set.pole(), sign.get());
        }
        if (placed.isEmpty()) {
            return plan;
        }
        BlockPlan.Builder builder = BlockPlan.builder(plan.dataVersion());
        Map<Long, Boolean> taken = new HashMap<>();
        for (BlockPlan.Block block : placed.values()) {
            taken.put(key3(block.x(), block.y(), block.z()), true);
        }
        for (BlockPlan.Block block : plan.blocks()) {
            if (!taken.containsKey(key3(block.x(), block.y(), block.z()))) {
                builder.set(block.x(), block.y(), block.z(), block.state(), block.data());
            }
        }
        placed.values().forEach(block -> builder.set(block.x(), block.y(), block.z(), block.state()));
        return builder.build();
    }

    /**
     * The pole and sign for traffic entering the road at {@code at} heading {@code travel}: {@link #INSET} blocks in, on the
     * outermost footway column on its near side, facing back at it.
     */
    private static void stand(Map<Long, BlockPlan.Block> placed, Map<Long, BlockPlan.Block> tops, RoadPlanParams.End at, Heading travel, boolean left,
            int width, String footwayBlock, String pole, String sign) {
        Vec2 along = travel.tangent();
        Vec2 right = travel.normal();
        double side = left ? -1 : 1;
        double baseX = at.x() + 0.5 + along.x() * INSET;
        double baseZ = at.z() + 0.5 + along.z() * INSET;
        BlockPlan.Block foot = null;
        for (double d = width / 2.0 + 0.5; d >= 0.5; d -= 0.5) {
            int x = (int) StrictMath.floor(baseX + right.x() * side * d);
            int z = (int) StrictMath.floor(baseZ + right.z() * side * d);
            BlockPlan.Block top = tops.get(key(x, z));
            if (top != null && blockId(top.state()).equals(footwayBlock)) {
                foot = top;
                break;
            }
        }
        if (foot == null) {
            return;
        }
        String facing = "facing=" + cardinal(travel.opposite());
        for (int i = 1; i <= POLES; i++) {
            put(placed, foot.x(), foot.y() + i, foot.z(), pole);
        }
        put(placed, foot.x(), foot.y() + POLES + 1, foot.z(), sign.replace(SignSet.FACING, facing));
    }

    private static void put(Map<Long, BlockPlan.Block> placed, int x, int y, int z, String state) {
        placed.put(key3(x, y, z), new BlockPlan.Block(x, y, z, state));
    }

    /** The block face nearest {@code heading}: Minecraft's north, east, south or west. */
    static String cardinal(Heading heading) {
        Vec2 t = heading.tangent();
        if (StrictMath.abs(t.x()) >= StrictMath.abs(t.z())) {
            return t.x() >= 0 ? "east" : "west";
        }
        return t.z() >= 0 ? "south" : "north";
    }

    private static String blockId(String state) {
        int open = state.indexOf('[');
        return open < 0 ? state : state.substring(0, open);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static long key3(int x, int y, int z) {
        return (((long) x & 0x3FFFFFF) << 38) | (((long) z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
