package com.example.aeronautics_ik.client.dev;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.BrainControllerBlock;
import com.example.aeronautics_ik.leg.FootType;
import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.leg.LegController;
import com.example.aeronautics_ik.locomotion.Leg;
import com.example.aeronautics_ik.locomotion.LocomotionTuning;
import com.example.aeronautics_ik.locomotion.ShipState;
import com.example.aeronautics_ik.locomotion.sable.SableShip;
import com.example.aeronautics_ik.locomotion.sable.ShipWalker;
import com.example.aeronautics_ik.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.Locale;

/**
 * Development-only: does a walker hold onto a wall or ceiling in real Sable physics? ({@code gradlew runWallhold},
 * {@code runCeilhold}.) A small ship is turned onto the surface with physics paused, its climb frame forced, then let
 * go; afterwards the grip is released to prove it was the grip holding it. Logged with the prefix {@code [aik-bench]}.
 */
final class ClimbBench {

    private static final int LEG = 5;
    private static final int Y = -35;

    private static Vector3d surfaceUp;   // null once released

    private ClimbBench() {}

    static void build(ServerLevel l, boolean ceiling, boolean heavy) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        int x = ceiling ? 0 : 17;
        double stand = LEG * LocomotionTuning.STAND_HEIGHT;
        if (ceiling) {
            for (int dx = -14; dx <= 14; dx++)
                for (int dz = -14; dz <= 14; dz++) l.setBlock(new BlockPos(dx, -10, dz), stone, Block.UPDATE_CLIENTS);
        } else {
            for (int y = -60; y <= -5; y++)
                for (int z = -14; z <= 14; z++) l.setBlock(new BlockPos(20, y, z), stone, Block.UPDATE_CLIENTS);
        }

        int r = heavy ? 4 : 2;
        BlockState deck = (heavy ? Blocks.NETHERITE_BLOCK : Blocks.IRON_BLOCK).defaultBlockState();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) l.setBlock(new BlockPos(x + dx, Y, dz), deck, Block.UPDATE_CLIENTS);
        BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState();
        leg(l, new BlockPos(x + r, Y, 0), brain.setValue(BrainControllerBlock.FACING, Direction.EAST));
        leg(l, new BlockPos(x - r, Y, 0), brain.setValue(BrainControllerBlock.FACING, Direction.WEST));
        leg(l, new BlockPos(x, Y, r), brain.setValue(BrainControllerBlock.FACING, Direction.SOUTH));
        leg(l, new BlockPos(x, Y, -r), brain.setValue(BrainControllerBlock.FACING, Direction.NORTH));

        cmd(l, String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x - r, Y, -r, x + r, Y, r));
        cmd(l, "sable paused true");
        cmd(l, "sable physics rotation @e set axis 0 0 1 " + (ceiling ? 180 : 90));
        cmd(l, ceiling
                ? String.format(Locale.ROOT, "sable physics translation @e set 0.5 %.2f 0.5", -10 - stand)
                : String.format(Locale.ROOT, "sable physics translation @e set %.2f %d.5 0.5", 20 - stand, Y));
        surfaceUp = ceiling ? new Vector3d(0, -1, 0) : new Vector3d(-1, 0, 0);
    }

    /**
     * The same walker as {@link #buildWalker}, on a plateau: it starts on top and walks off the far edge, down a drop
     * of {@code drop} blocks onto the lower ground. Walks toward +z, like the walls.
     */
    static void buildLedge(ServerLevel l, int half, int leg, boolean heavy, int drop) {
        buildLedge(l, half, leg, heavy, drop, 0);
    }

    /**
     * As above; with {@code terrace} > 0 the ground beyond the edge steps down one block every {@code terrace} blocks,
     * like the terraces of a grass hillside, instead of one drop.
     */
    static void buildLedge(ServerLevel l, int half, int leg, boolean heavy, int drop, int terrace) {
        buildLedge(l, half, leg, heavy, drop, terrace, FootType.GRIP);
    }

    /** As above, with the given foot (claws, when testing feet that don't grip). */
    static void buildLedge(ServerLevel l, int half, int leg, boolean heavy, int drop, int terrace, FootType foot) {
        surfaceUp = null;
        BlockState stone = Blocks.STONE.defaultBlockState();
        int edgeZ = half + leg + 8, width = half + leg + 16;
        int plateauTop = -60 + drop;   // the plateau's top surface, y
        int zEnd = terrace > 0 ? edgeZ + terrace * (drop + 1) : edgeZ;
        for (int x = -width; x <= width; x++)
            for (int z = -width; z <= zEnd; z++) {
                int top = plateauTop;
                if (z > edgeZ) top = terrace > 0 ? Math.max(-60, plateauTop - 1 - (z - edgeZ - 1) / terrace) : -60;
                for (int y = -61; y < top; y++) l.setBlock(new BlockPos(x, y, z), stone, Block.UPDATE_CLIENTS);
            }

        placeShip(l, half, leg, heavy, foot, plateauTop);
    }


    /** The walker itself, standing at {@code plateauTop} (a deck, its legs, the Gait Clock). */
    static void placeShip(ServerLevel l, int half, int leg, boolean heavy, FootType foot, int plateauTop) {
        int y = (int) Math.floor(plateauTop + leg * LocomotionTuning.STAND_HEIGHT);
        int layers = heavy ? 9 : 1;
        BlockState deck = (heavy ? Blocks.NETHERITE_BLOCK : Blocks.IRON_BLOCK).defaultBlockState();
        for (int dx = -half; dx <= half; dx++)
            for (int dz = -half; dz <= half; dz++)
                for (int dy = 0; dy < layers; dy++) l.setBlock(new BlockPos(dx, y + dy, dz), deck, Block.UPDATE_CLIENTS);
        LegConfig cfg = new LegConfig(leg, 2, 0, 0, foot);
        BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState();
        int off = half / 2;
        for (int s = -1; s <= 1; s += 2) {
            leg(l, new BlockPos(half, y, s * off), brain.setValue(BrainControllerBlock.FACING, Direction.EAST), cfg);
            leg(l, new BlockPos(-half, y, s * off), brain.setValue(BrainControllerBlock.FACING, Direction.WEST), cfg);
        }
        leg(l, new BlockPos(0, y, half), brain.setValue(BrainControllerBlock.FACING, Direction.SOUTH), cfg);
        leg(l, new BlockPos(0, y, -half), brain.setValue(BrainControllerBlock.FACING, Direction.NORTH), cfg);
        l.setBlock(new BlockPos(0, y + layers, 0), ModBlocks.GAIT_CLOCK.get().defaultBlockState()
                .setValue(com.example.aeronautics_ik.block.GaitClockBlock.FACING, Direction.NORTH), Block.UPDATE_CLIENTS);
        l.setBlock(new BlockPos(0, y + layers + 1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        cmd(l, String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", -half, y, -half, half, y + layers + 1, half));
    }

    /** Flat ground with a one-block ridge across the path at z = 20, and the walker standing on the floor. */
    static void buildRidge(ServerLevel l, int half, int leg, boolean heavy, FootType foot) {
        surfaceUp = null;
        BlockState stone = Blocks.STONE.defaultBlockState();
        int width = half + leg + 16;
        for (int x = -width; x <= width; x++)
            for (int z = 20; z <= 21; z++) l.setBlock(new BlockPos(x, -60, z), stone, Block.UPDATE_CLIENTS);
        placeShip(l, half, leg, heavy, foot, -60);
    }

    private static void leg(ServerLevel l, BlockPos p, BlockState controller) {
        leg(l, p, controller, new LegConfig(LEG, 1, 0, 0, FootType.CLAW));
    }

    private static void leg(ServerLevel l, BlockPos p, BlockState controller, LegConfig cfg) {
        l.setBlock(p, controller, Block.UPDATE_CLIENTS);
        if (l.getBlockEntity(p) instanceof LegController c) c.configure(cfg);
    }

    /**
     * A cliff to the south and a ship with Grip feet walking at it, on its own: nothing forced. With a roof, the cliff
     * has an overhang running back over the start, so the ship goes ground, wall, ceiling.
     *
     * @param half  half the deck's width
     * @param leg   leg length
     * @param roof  whether there's an overhang
     */
    static void buildWalker(ServerLevel l, int half, int leg, boolean heavy, boolean roof) {
        surfaceUp = null;
        BlockState stone = Blocks.STONE.defaultBlockState();
        int wallZ = half + leg + 8, top = -60 + 20 + 2 * leg, width = half + leg + 16;
        for (int x = -width; x <= width; x++)
            for (int y = -60; y < top; y++)
                for (int z = wallZ; z < wallZ + 2 * leg + 12; z++) l.setBlock(new BlockPos(x, y, z), stone, Block.UPDATE_CLIENTS);
        if (roof) {
            for (int x = -width; x <= width; x++)
                for (int z = -width; z < wallZ; z++)
                    for (int y = top - 2; y < top + 10; y++) l.setBlock(new BlockPos(x, y, z), stone, Block.UPDATE_CLIENTS);
        }

        int y = (int) Math.floor(-60 + leg * LocomotionTuning.STAND_HEIGHT);
        BlockState deck = (heavy ? Blocks.NETHERITE_BLOCK : Blocks.IRON_BLOCK).defaultBlockState();
        int layers = heavy ? 9 : 1;
        for (int dx = -half; dx <= half; dx++)
            for (int dz = -half; dz <= half; dz++)
                for (int dy = 0; dy < layers; dy++) l.setBlock(new BlockPos(dx, y + dy, dz), deck, Block.UPDATE_CLIENTS);
        LegConfig cfg = new LegConfig(leg, 2, 0, 0, FootType.GRIP);
        BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState();
        int off = half / 2;
        for (int s = -1; s <= 1; s += 2) {
            leg(l, new BlockPos(half, y, s * off), brain.setValue(BrainControllerBlock.FACING, Direction.EAST), cfg);
            leg(l, new BlockPos(-half, y, s * off), brain.setValue(BrainControllerBlock.FACING, Direction.WEST), cfg);
        }
        leg(l, new BlockPos(0, y, half), brain.setValue(BrainControllerBlock.FACING, Direction.SOUTH), cfg);
        leg(l, new BlockPos(0, y, -half), brain.setValue(BrainControllerBlock.FACING, Direction.NORTH), cfg);
        l.setBlock(new BlockPos(0, y + layers, 0), ModBlocks.GAIT_CLOCK.get().defaultBlockState()
                .setValue(com.example.aeronautics_ik.block.GaitClockBlock.FACING, Direction.NORTH), Block.UPDATE_CLIENTS);
        l.setBlock(new BlockPos(0, y + layers + 1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        cmd(l, String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", -half, y, -half, half, y + layers + 1, half));
    }

    static void release() {
        surfaceUp = null;
        ShipWalker.all().values().forEach(w -> w.locomotion().setClimbUp(null));
    }

    static void tick(int t, String step) {
        ShipWalker.all().forEach((ship, walker) -> {
            if (surfaceUp != null) walker.locomotion().setClimbUp(surfaceUp);
            if (t % 20 != 0) return;
            ShipState state = SableShip.lastTick(ship);
            if (state == null) return;
            Vector3d up = surfaceUp == null ? walker.locomotion().framed(state).up() : surfaceUp;
            double tilt = Math.toDegrees(state.shipUp().angle(up));
            Vector3d fwd = state.pose.dirToWorld(new Vector3d(0, 0, 1));
            int planted = 0, holding = 0;
            StringBuilder faces = new StringBuilder();
            for (Leg leg : walker.locomotion().legs()) {
                if (leg.planted != null) planted++;
                if (leg.supporting(state.pose.toWorld(leg.spec.hipLocal()))) holding++;
                Vector3d n = leg.plantedNormal;
                faces.append(leg.stepping ? '*' : n == null ? '-' : n.y > 0.5 ? 'U' : n.y < -0.5 ? 'D' : n.z < -0.5 ? 'N' : n.z > 0.5 ? 'S' : n.x > 0 ? 'E' : 'W');
            }
            AeronauticsIK.LOGGER.info(String.format(Locale.ROOT,
                    "[aik-bench] climb %s t=%d com=(%.2f %.2f %.2f) vel=(%.2f %.2f %.2f) fwd=(%.2f %.2f %.2f) up=(%.2f %.2f %.2f) tiltOffSurface=%.1f planted=%d holding=%d feet=%s pace=%.2f strain=%.2f mass=%.0f trim=%.4f",
                    step, t, state.com.x, state.com.y, state.com.z, state.velocity.x, state.velocity.y, state.velocity.z,
                    fwd.x, fwd.y, fwd.z, up.x, up.y, up.z, tilt, planted, holding, faces, walker.locomotion().pace(), walker.locomotion().strain(),
                    state.mass, walker.locomotion().holdTrimShare(state)));
        });
    }

    private static void cmd(ServerLevel l, String c) {
        l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack(), c);
    }
}
