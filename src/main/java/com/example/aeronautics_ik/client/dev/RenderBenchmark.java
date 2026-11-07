package com.example.aeronautics_ik.client.dev;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.SuperconductorField;
import com.example.aeronautics_ik.block.BrainControllerBlock;
import com.example.aeronautics_ik.block.GaitClockBlock;
import com.example.aeronautics_ik.block.HumanoidBrainControllerBlock;
import com.example.aeronautics_ik.leg.FootType;
import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.leg.LegController;
import com.example.aeronautics_ik.registry.ModBlocks;
import net.minecraft.core.Direction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Development-only rendering benchmark: how frame time scales with block count, in the world and on ships.
 *
 * <p>Inert unless the game runs with {@code -Daeronautics_ik.bench=true} ({@code gradlew runBench}). Then it creates a
 * superflat world, and for each scenario places the blocks from the integrated server, lets the chunk meshes rebuild,
 * records every frame's duration for a few seconds and writes the results to {@code aik_bench.txt} in the game
 * directory (and the log, prefixed {@code [aik-bench]}). It quits when done.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class RenderBenchmark {

    /** "true": the performance suite; "legs": the leg showcase (customization and humanoid legs, screenshots). */
    private static final String SUITE = suite();
    private static final boolean ENABLED = !SUITE.isEmpty() && !SUITE.equals("false");
    private static final int SETTLE_TICKS = 80;    // chunk meshes rebuild, arcs and hum start
    private static final int MEASURE_TICKS = 120;  // 6 s of frames
    private static final int CAM_X = 0, CAM_Y = 22, CAM_Z = -26;

    private RenderBenchmark() {}

    /**
     * From the system property, or for a launcher that's already running (and so can't take new JVM arguments) from a
     * file named aik_bench_suite.txt in the game directory, which is deleted at once so only that one launch runs it.
     */
    private static String suite() {
        String suite = System.getProperty("aeronautics_ik.bench", "");
        if (!suite.isEmpty()) return suite;
        Path file = Path.of("aik_bench_suite.txt");
        try {
            if (Files.exists(file)) {
                suite = Files.readString(file).trim();
                Files.delete(file);
            }
        } catch (IOException e) {
            AeronauticsIK.LOGGER.warn("[aik-bench] couldn't read {}", file, e);
        }
        return suite;
    }

    /** @param camera where to look from ({@code /tp} x y z yaw pitch); @param time {@code /time set} value */
    private record Step(String name, int blocks, Setup setup, String camera, String time) {
        Step(String name, int blocks, Setup setup) {
            this(name, blocks, setup, CAM_X + " " + CAM_Y + " " + CAM_Z + " 0 0", "noon");
        }
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<BlockPos> PLACED = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static final List<Long> FRAMES = new ArrayList<>();

    private static boolean worldRequested;
    private static int step = -1;
    private static int timer;
    private static boolean measuring;
    private static long lastFrame;
    private static List<Vec3> centresBefore = List.of();

    // ── Scenarios ───────────────────────────────────────────────────────────────

    private static void plan() {
        if (SUITE.equals("legs")) {
            planLegs();
            return;
        }
        if (SUITE.equals("turrets")) {
            planTurrets();
            return;
        }
        if (SUITE.equals("turretbase")) {
            planTurretBase();
            return;
        }
        if (SUITE.equals("renderreach")) {
            planRenderReach();
            return;
        }
        if (SUITE.equals("longrange")) {
            planLongRange();
            return;
        }
        if (SUITE.equals("climbwall") || SUITE.equals("climbceil") || SUITE.equals("climbbig") || SUITE.equals("climbledge") || SUITE.equals("climbledge3") || SUITE.equals("climbterrace") || SUITE.equals("climbledgeheavy") || SUITE.equals("clawedge") || SUITE.equals("ridgeheavy")) {
            boolean big = SUITE.equals("climbbig"), roof = SUITE.equals("climbceil"), ledge = SUITE.equals("climbledge") || SUITE.equals("climbledge3") || SUITE.equals("climbterrace");
            String cam = ledge ? "-30 -30 12 -90 10" : big ? "-90 -10 35 -90 12" : roof ? "-48 -36 14 -90 8" : "-14 -36 8 -66 0";
            STEPS.add(new Step(SUITE + ": walking (1)", 2, l -> {
                if (SUITE.equals("climbledgeheavy")) ClimbBench.buildLedge(l, 7, 24, true, 10, 0);
                else if (SUITE.equals("clawedge")) ClimbBench.buildLedge(l, 3, 8, false, 3, 0, FootType.CLAW);
                else if (SUITE.equals("ridgeheavy")) ClimbBench.buildRidge(l, 7, 24, true, FootType.CLAW);
                else if (ledge) ClimbBench.buildLedge(l, 3, 8, false, SUITE.equals("climbledge3") ? 3 : 10, SUITE.equals("climbterrace") ? 3 : 0);
                else ClimbBench.buildWalker(l, big ? 7 : 3, big ? 24 : 8, big, roof);
            }, cam, "noon"));
            for (int i = 2; i <= (big || SUITE.equals("climbledgeheavy") || SUITE.equals("ridgeheavy") ? 14 : 10); i++) STEPS.add(new Step(SUITE + ": walking (" + i + ")", 2, l -> {}, cam, "noon"));
            return;
        }
        if (SUITE.equals("wallhold") || SUITE.equals("ceilhold") || SUITE.equals("wallheavy")) {
            boolean ceiling = SUITE.equals("ceilhold"), heavy = SUITE.equals("wallheavy");
            String cam = ceiling ? "0 -19 -20 0 -15" : "10 -35 -20 0 0";
            STEPS.add(new Step(SUITE + ": on the surface, physics paused", 2, l -> ClimbBench.build(l, ceiling, heavy), cam, "noon"));
            STEPS.add(new Step(SUITE + ": physics on, gripping (1)", 2, l -> command(l.getServer(), "sable paused false"), cam, "noon"));
            STEPS.add(new Step(SUITE + ": gripping (2)", 2, l -> {}, cam, "noon"));
            STEPS.add(new Step(SUITE + ": gripping (3)", 2, l -> {}, cam, "noon"));
            STEPS.add(new Step(SUITE + ": grip released", 2, l -> ClimbBench.release(), cam, "noon"));
            return;
        }
        if (SUITE.equals("lopsided")) {
            // A castle with a solid netherite tower over one side: power 1, then the readout's power on the
            // overloaded legs only; the screen opened on one of them; foot light sampled old and new way.
            Setup build = l -> {
                for (int dx = 0; dx <= 4; dx++)
                    for (int dy = 1; dy <= 20; dy++)
                        for (int dz = 3; dz <= 17; dz++) put(l, new BlockPos(56 + dx, -45 + dy, dz), Blocks.NETHERITE_BLOCK.defaultBlockState());
                castle(l, 40, -45, 0, 21, 22, 24, 32, 8, false, false);
            };
            STEPS.add(new Step("lopsided: castle, tower on the east side, all legs at power 1", 2, build, "50 -38 -40 0 10", "noon"));
            STEPS.add(new Step("lopsided: every leg at power 0.25 (too weak)", 2, l -> setAllPower(1), "50 -38 -40 0 10", "noon"));
            STEPS.add(new Step("lopsided: readout's power on overloaded legs only", 2, RenderBenchmark::applySuggestedPower, "50 -38 -40 0 10", "noon"));
            STEPS.add(new Step("lopsided: powered, standing", 2, l -> {}, "50 -38 -40 0 10", "noon"));
            STEPS.add(new Step("lopsided: screen of an overloaded leg", 2, l -> {}, "50 -38 -40 0 10", "noon"));
            return;
        }
        if (SUITE.equals("extreme")) {
            // Far heavier and wider than its legs are long: 25 x 25, 18 tall, a solid 11x7x11 netherite core.
            Setup build = l -> {
                for (int dx = -5; dx <= 5; dx++)
                    for (int dy = 1; dy <= 7; dy++)
                        for (int dz = -5; dz <= 5; dz++) put(l, new BlockPos(42 + dx, -43 + dy, 12 + dz), Blocks.NETHERITE_BLOCK.defaultBlockState());
                castle(l, 30, -43, 0, 25, 18, 32, 32, 8, true);
            };
            STEPS.add(new Step("extreme: castle 25x25x18, netherite core, 8 legs x 32 at 32 px", 2, build, "42 -30 -55 0 10", "noon"));
            for (int i = 1; i <= 3; i++) STEPS.add(new Step("extreme: walking (" + i + ")", 2, l -> {}, "42 -30 -55 0 10", "noon"));
            return;
        }
        if (SUITE.equals("heavy")) {
            // A medium house, then a heavy castle, each walking forward; logs say what holds them back.
            STEPS.add(new Step("heavy: medium house (9x9 stone, 4 legs x 12)", 2, l -> castle(l, -40, -53, 0, 9, 6, 12, 0, 4, false), "-35 -48 -30 0 12", "noon"));
            STEPS.add(new Step("heavy: medium house walking", 2, l -> {}, "-35 -48 -30 0 12", "noon"));
            STEPS.add(new Step("heavy: castle (15x15, netherite floor, 8 legs x 24 at 32 px)", 2, l -> castle(l, 30, -47, 0, 15, 10, 24, 32, 8, true), "37 -40 -45 0 12", "noon"));
            STEPS.add(new Step("heavy: castle walking (1)", 2, l -> {}, "37 -40 -45 0 12", "noon"));
            STEPS.add(new Step("heavy: castle walking (2)", 2, l -> {}, "37 -40 -45 0 12", "noon"));
            return;
        }
        if (SUITE.equals("sit")) {
            // Two real ships with a Locomotion Core powered from below (sit), then released, then powered again.
            String cam = "0 -55 -18 0 6";
            STEPS.add(new Step("sit: insect ship + humanoid ship, cores powered from below", 2, l -> {
                insectShip(l, -9, -58, 0);
                sittingRobot(l, 9, -56, 0);
            }, cam, "noon"));
            STEPS.add(new Step("sit: redstone removed (should stay down 5 s, then stand)", 2, l -> setSitSignal(l, false), cam, "noon"));
            STEPS.add(new Step("sit: standing again", 2, l -> {}, cam, "noon"));
            STEPS.add(new Step("sit: redstone back (sits again)", 2, l -> setSitSignal(l, true), cam, "noon"));
            return;
        }
        if (SUITE.equals("shadows")) {
            // Run with a shader pack (Iris): long morning shadows of a ship's legs, a leg in the world and a pillar.
            Setup scene = l -> {
                walker(l, 0, true, false);   // standing robot on a ship (gyros, no Locomotion Core)
                BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState().setValue(BrainControllerBlock.FACING, Direction.NORTH);
                leg(l, new BlockPos(7, -56, 0), brain, new LegConfig(5, 1, 6, 4, FootType.CUBE));   // a leg in the world
                for (int y = -60; y <= -55; y++) put(l, new BlockPos(-7, y, 0), Blocks.IRON_BLOCK.defaultBlockState());
            };
            STEPS.add(new Step("shadows: ship robot | world leg | pillar, morning", 3, scene, "0 -54 -13 0 8", "1000"));
            STEPS.add(new Step("shadows: same, afternoon", 3, l -> {}, "0 -54 -13 0 8", "10000"));
            return;
        }
        if (SUITE.equals("smooth")) {
            // A walking robot; every frame samples the drawn stepping feet (see onFrame) to measure stutter.
            STEPS.add(new Step("smooth: humanoid ship + 2 gyroscopes, standing up", 2, l -> walker(l, 0, true, true), "14 -55 10 90 5", "noon"));
            for (int i = 1; i <= 2; i++) {
                STEPS.add(new Step("smooth: walking (" + i + ")", 2, l -> {}, "14 -55 10 90 5", "noon"));
            }
            return;
        }
        BlockState sc = ModBlocks.SUPERCONDUCTOR.get().defaultBlockState();
        BlockState core = ModBlocks.GAIT_CLOCK.get().defaultBlockState();
        BlockState coil = ModBlocks.ELECTRO_LIFT_COIL.get().defaultBlockState();
        STEPS.add(new Step("baseline (nothing placed)", 0, l -> {}));
        int[][] walls = {{100, 10, 10, 1}, {500, 25, 20, 1}, {1000, 25, 20, 2}, {3000, 30, 25, 4}, {3720, 31, 30, 4}};
        for (int[] w : walls) {
            STEPS.add(new Step("Superconductor wall " + w[1] + "x" + w[2] + "x" + w[3], w[0], l -> box(l, sc, -w[1] / 2, 6, 10, w[1], w[2], w[3], 1)));
        }
        // Worst case for the new model: no two Superconductors touch, so no face is ever culled.
        STEPS.add(new Step("Superconductor lattice 20x15x10, every other block (nothing culled)", 3000, l -> box(l, sc, -20, 6, 10, 20, 15, 10, 2)));
        STEPS.add(new Step("Locomotion Core wall 30x25x4 (reference)", 3000, l -> box(l, core, -15, 6, 10, 30, 25, 4, 1)));
        STEPS.add(new Step("Electro Lift Coil wall 25x20x2 (still a per-frame renderer)", 1000, l -> box(l, coil, -12, 6, 10, 25, 20, 2, 1)));
        STEPS.add(new Step("Electro Lift Coil wall 30x25x4 (still a per-frame renderer)", 3000, l -> box(l, coil, -15, 6, 10, 30, 25, 4, 1)));
        // Ships, kept (not cleared) from one step to the next: 1, 2, 3 ships of 1000, then a 3000 one on top.
        for (int k = 0; k < 3; k++) {
            int x0 = -18 + 13 * k;
            int n = k + 1;
            STEPS.add(new Step(n + " ship(s) of 1000 Superconductors (10x10x10)", 1000 * n, l -> ship(l, sc, x0, 6, 10, 10, 10, 10)));
        }
        STEPS.add(new Step("4 ships: + one of 3000 Superconductors (15x20x10)", 6000, l -> ship(l, sc, -7, 20, 10, 15, 20, 10)));
        // Close up, inside arc range, to see the arcs, the hum's budget and the glow: by day, then at night.
        STEPS.add(new Step("4 ships, 6000 Superconductors, close up (arcs in range), day", 6000, l -> {}, "0 11 0 0 0", "noon"));
        STEPS.add(new Step("4 ships, 6000 Superconductors, close up (arcs in range), night", 6000, l -> {}, "0 11 0 0 0", "midnight"));
    }

    private interface Setup { void run(ServerLevel level); }

    // ── Turrets (see TurretBench) ───────────────────────────────────────────────

    private static void planTurrets() {
        String wide = "11 30 -11 45 20", ship = "6 31 -7 0 35";
        planTurretBase();
        STEPS.add(new Step("plasma, six faces", 6, l -> TurretBench.sixFaces(l, RenderBenchmark::putIn, ModBlocks.PLASMA_TURRET.get(), 8), wide, "noon"));
        STEPS.add(new Step("laser, six faces", 6, l -> { clear(l); TurretBench.sixFaces(l, RenderBenchmark::putIn, ModBlocks.LASER_TURRET.get(), 8); }, wide, "noon"));
        STEPS.add(new Step("coil, six faces", 6, l -> { clear(l); TurretBench.sixFaces(l, RenderBenchmark::putIn, ModBlocks.COIL_TURRET.get(), 7); }, wide, "noon"));
        STEPS.add(new Step("no target: all fire forward", 3, l -> { clear(l); TurretBench.noTarget(l, RenderBenchmark::putIn); }, "0 29 9 180 25", "noon"));
        planLongRange();
        STEPS.add(new Step("long range: bolts burn out", 1, l -> { clear(l); TurretBench.burnOut(l, RenderBenchmark::putIn); }, "0 29 9 180 10", "noon"));
        STEPS.add(new Step("settings screen", 3, l -> {}, "0 29 9 180 25", "noon"));
        STEPS.add(new Step("items", 0, l -> { clear(l); TurretBench.items(l); }, "0 25 -2 0 0", "noon"));
        STEPS.add(new Step("rules: bottom signal only, categories, power cut", 3, l -> { clear(l); TurretBench.rules(l, RenderBenchmark::putIn); }, "0 32 14 180 25", "noon"));
        STEPS.add(new Step("placed as a player would", 6, l -> { clear(l); TurretBench.placeOnGround(l, RenderBenchmark::putIn); }, "0 30 -8 0 30", "noon"));
        STEPS.add(new Step("coil weapon in hand", 0, l -> { clear(l); TurretBench.handHeld(l); }, "0 25 0 0 0", "noon"));
        STEPS.add(new Step("beams: explosive on dirt, incendiary on planks", 2, l -> { clear(l); TurretBench.beams(l, RenderBenchmark::putIn); }, "0 33 3 180 20", "noon"));
        STEPS.add(new Step("crossing flyer, plasma leads it", 1, l -> { clear(l); TurretBench.crossing(l, RenderBenchmark::putIn); }, wide, "noon"));
        if (net.neoforged.fml.ModList.get().isLoaded("matrixsentinels")) {
            STEPS.add(new Step("sentinels, real AI", 3, l -> { clear(l); TurretBench.sentinels(l, RenderBenchmark::putIn); }, "0 34 16 180 25", "noon"));
        }
        STEPS.add(new Step("ship: deck and side turrets, tilted 28 degrees", 4, l -> { clear(l); TurretBench.ship(l, 0, 20, 0); }, ship, "noon"));
        STEPS.add(new Step("ship: placing on the tilted deck", 5, l -> TurretBench.placeOnShip(l, new Vec3(6, 21, 6)), ship, "noon"));
        STEPS.add(new Step("ship: rolling", 4, l -> {}, ship, "noon"));
        STEPS.add(new Step("forty turrets on one ship", 40, l -> TurretBench.many(l, 400, 20, 0), "410 45 -25 0 30", "noon"));
    }

    private static void planLongRange() {
        STEPS.add(new Step("long range: laser alone at 90", 1, l -> { clear(l); TurretBench.longRange(l, RenderBenchmark::putIn, ModBlocks.LASER_TURRET.get(), 90); }, "0 29 -9 0 10", "noon"));
        STEPS.add(new Step("long range: plasma alone at 110", 1, l -> { clear(l); TurretBench.longRange(l, RenderBenchmark::putIn, ModBlocks.PLASMA_TURRET.get(), 110); }, "0 29 30 0 10", "noon"));
        STEPS.add(new Step("long range: plasma alone at 170", 1, l -> { clear(l); TurretBench.longRange(l, RenderBenchmark::putIn, ModBlocks.PLASMA_TURRET.get(), 170); }, "0 29 80 0 10", "noon"));
    }

    /** A ship with 12 modelled block entities from near and far, facing it and away. Ship centre: 6 41 6. */
    private static void planRenderReach() {
        STEPS.add(new Step("reach: 30 blocks", 12, l -> TurretBench.reachShip(l, 0, 40, 0), "6 50 -24 0 15", "noon"));
        STEPS.add(new Step("reach: 30 blocks, facing away (near: as before)", 12, l -> {}, "6 50 -24 180 15", "noon"));
        STEPS.add(new Step("reach: 100 blocks", 12, l -> {}, "6 60 -94 0 11", "noon"));
        STEPS.add(new Step("reach: 100 blocks, ship at the screen edge", 12, l -> {}, "6 60 -94 35 11", "noon"));
        STEPS.add(new Step("reach: 100 blocks, facing away", 12, l -> {}, "6 60 -94 180 11", "noon"));
        STEPS.add(new Step("reach: 200 blocks", 12, l -> {}, "6 60 -194 0 5", "noon"));
        STEPS.add(new Step("reach: 300 blocks", 12, l -> {}, "6 60 -294 0 4", "noon"));
        STEPS.add(new Step("reach: 345 blocks, past ship tracking", 12, l -> {}, "6 60 -339 0 3", "noon"));
    }

    /** The base seen from behind and below, on the ground and on a ship. */
    private static void planTurretBase() {
        STEPS.add(new Step("base: on a block, from below", 4, l -> { TurretBench.logCulling(); TurretBench.baseOnGround(l, RenderBenchmark::putIn); }, "4 20 -8 31 -35", "noon"));
        STEPS.add(new Step("base: side mounts from behind", 4, l -> TurretBench.baseOnGround(l, RenderBenchmark::putIn), "0 27 -3 -60 10", "noon"));
        STEPS.add(new Step("base: on a little ship, from below", 2, l -> TurretBench.baseOnShip(l, 200, 30, 0), "196 25 -6 -35 -37", "noon"));
    }

    private static void putIn(BlockPos p, BlockState s) {
        ServerLevel l = Minecraft.getInstance().getSingleplayerServer().overworld();
        put(l, p, s);
    }

    // ── Leg showcase ────────────────────────────────────────────────────────────

    private static void planLegs() {
        BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState().setValue(BrainControllerBlock.FACING, Direction.NORTH);
        BlockState air = Blocks.AIR.defaultBlockState();
        // 1. Insect legs, length 6: every foot, root/tip widths, knees, and materials (below = segments, above = knees).
        Object[][] insects = {
                {LegConfig.DEFAULT, air, air},
                {new LegConfig(6, 1, 0, 0, FootType.CLAW), Blocks.COPPER_BLOCK.defaultBlockState(), Blocks.GOLD_BLOCK.defaultBlockState()},
                {new LegConfig(6, 2, 0, 0, FootType.NONE), Blocks.SEA_LANTERN.defaultBlockState(), Blocks.IRON_BLOCK.defaultBlockState()},
                {new LegConfig(6, 1, 16, 3, FootType.CUBE), Blocks.GLASS.defaultBlockState(), Blocks.GLOWSTONE.defaultBlockState()},
                {new LegConfig(6, 3, 4, 14, FootType.CLAW), Blocks.OAK_LOG.defaultBlockState(), Blocks.DIAMOND_BLOCK.defaultBlockState()},
                {new LegConfig(6, 4, 10, 4, FootType.CLAW), Blocks.NETHERITE_BLOCK.defaultBlockState(), Blocks.AMETHYST_BLOCK.defaultBlockState()},
        };
        STEPS.add(new Step("insect legs: default | claw copper/gold | no foot, 2 knees, sea lantern | root 16 tip 3 glass/glowstone | root 4 tip 14, 3 knees | 4 knees, claw", 6, l -> {
            for (int i = 0; i < insects.length; i++) {
                BlockPos at = new BlockPos(-15 + 6 * i, 20, 10);
                put(l, at.below(), (BlockState) insects[i][1]);
                put(l, at.above(), (BlockState) insects[i][2]);
                leg(l, at, brain, (LegConfig) insects[i][0]);
            }
        }, "0 25 -12 0 15", "noon"));
        STEPS.add(new Step("insect legs at night (glowing materials)", 6, l -> {}, "0 25 -12 0 15", "midnight"));
        // 2. Long legs: 32 blocks with 1 knee, 20 with 8, 32 with 16.
        STEPS.add(new Step("long legs: 32 / 1 knee, 20 / 8 knees, 32 / 16 knees", 3, l -> {
            leg(l, new BlockPos(-14, 44, 16), brain, new LegConfig(32, 1, 0, 0, FootType.CUBE));
            leg(l, new BlockPos(0, 44, 16), brain, new LegConfig(20, 8, 12, 5, FootType.CLAW));
            leg(l, new BlockPos(14, 44, 16), brain, new LegConfig(32, 16, 0, 0, FootType.CLAW));
        }, "0 30 -42 0 0", "noon"));
        // 3. Humanoid robots: front view, side view, and a styled side view (front/back blocks, 3 knees, claws).
        STEPS.add(new Step("humanoid robots: front | side | side with 3 knees, claws, root 12 tip 6, front copper / back gold", 6, l -> {
            robot(l, -9, 20, 10, Direction.NORTH, LegConfig.DEFAULT.withLength(6), null, null);
            robot(l, 0, 20, 10, Direction.WEST, LegConfig.DEFAULT.withLength(6), null, null);
            robot(l, 9, 20, 10, Direction.WEST, new LegConfig(6, 3, 12, 6, FootType.CLAW),
                    Blocks.COPPER_BLOCK.defaultBlockState(), Blocks.GOLD_BLOCK.defaultBlockState());
        }, "0 21 -6 0 5", "noon"));
        // 4. A humanoid robot walking: a real ship, two humanoid legs, a Locomotion Core driven by a redstone block.
        STEPS.add(new Step("humanoid ship: assembled, standing up", 2, l -> walker(l, 0, false, true), "14 -55 10 90 5", "noon"));
        for (int i = 1; i <= 3; i++) {
            STEPS.add(new Step("humanoid ship: walking (" + i + ")", 2, l -> {}, "14 -55 10 90 5", "noon"));
        }
        // 5. The same robot the way players build walkers: one Advanced Gyroscope holding it upright (Gyroscope
        // mode), one holding its heading (Inertial Damper).
        STEPS.add(new Step("humanoid ship + 2 gyroscopes: assembled, standing up", 2, l -> walker(l, 60, true, true), "74 -55 10 90 5", "noon"));
        for (int i = 1; i <= 3; i++) {
            STEPS.add(new Step("humanoid ship + 2 gyroscopes: walking (" + i + ")", 2, l -> {}, "74 -55 10 90 5", "noon"));
        }
    }

    /** Diagnostics: each walking ship's pose, motion, mass and legs (server thread). */
    private static void logWalkers(int t) {
        for (var e : com.example.aeronautics_ik.locomotion.sable.ShipWalker.all().entrySet()) {
            var state = com.example.aeronautics_ik.locomotion.sable.SableShip.lastTick(e.getKey());
            if (state == null) continue;
            org.joml.Vector3d up = state.up(), shipUp = state.shipUp();
            double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.dot(shipUp)))));
            var loco = e.getValue().locomotion();
            StringBuilder sb = new StringBuilder(String.format(Locale.ROOT,
                    "walk tick=%d hullBottom=%.2f crouch=%.2f t=%3d com=(%.2f %.2f %.2f) tilt=%.1f vel=(%.2f %.2f %.2f) angVel=(%.2f %.2f %.2f) mass=%.0f I=(%.0f %.0f %.0f) strain=%.2f pace=%.2f |",
                    e.getKey().getLevel().getGameTime(), e.getKey().boundingBox().minY(), loco.crouch(),
                    t, state.com.x, state.com.y, state.com.z, tilt, state.velocity.x, state.velocity.y, state.velocity.z,
                    state.angularVelocity.x, state.angularVelocity.y, state.angularVelocity.z, state.mass,
                    state.inertia.m00(), state.inertia.m11(), state.inertia.m22(), loco.strain(), loco.pace()));
            for (var leg : loco.legs()) {
                org.joml.Vector3d hip = state.pose.toWorld(leg.spec.hipLocal());
                org.joml.Vector3d foot = leg.foot(up);
                org.joml.Vector3d hv = state.velocityAt(hip);
                sb.append(String.format(Locale.ROOT, " [%s %s need=%.2f hipVel=(%.2f %.2f %.2f) home=%s hold=%s hip=(%.1f %.1f %.1f) foot=%s]",
                        leg.key, leg.stepping ? "step" : leg.planted != null ? "plant" : "none", leg.need, hv.x, hv.y, hv.z,
                        leg.home == null ? "-" : String.format(Locale.ROOT, "(%.1f %.1f)", leg.home.x, leg.home.z),
                        leg.foothold == null ? "-" : String.format(Locale.ROOT, "(%.1f %.1f)", leg.foothold.x, leg.foothold.z),
                        hip.x, hip.y, hip.z,
                        foot == null ? "-" : String.format(Locale.ROOT, "(%.1f %.1f %.1f)", foot.x, foot.y, foot.z)));
            }
            log(sb.toString());
        }
    }

    /** Every leg whose readout says it needs more than its power gets about 1.2x what it needs (like the screen says). */
    private static boolean climbSuite() {
        return SUITE.equals("wallhold") || SUITE.equals("ceilhold") || SUITE.equals("wallheavy")
                || SUITE.equals("climbwall") || SUITE.equals("climbceil") || SUITE.equals("climbbig") || SUITE.equals("climbledge") || SUITE.equals("climbledge3") || SUITE.equals("climbterrace") || SUITE.equals("climbledgeheavy") || SUITE.equals("clawedge") || SUITE.equals("ridgeheavy");
    }

    private static void applySuggestedPower(ServerLevel l) {
        for (var e : com.example.aeronautics_ik.locomotion.sable.ShipWalker.all().entrySet()) {
            var loco = e.getValue().locomotion();
            for (var leg : loco.legs()) {
                double need = loco.requiredPower().getOrDefault(leg.key, 0.0);
                if (need > leg.spec.power() && l.getBlockEntity((BlockPos) leg.key) instanceof LegController c) {
                    int quarters = (int) Math.ceil(need * 1.2 * 4);
                    c.configure(c.legConfig().withPower(quarters));
                    log(String.format(Locale.ROOT, "power: leg %s needed %.2fx, set %.2fx", leg.key, need, quarters / 4.0));
                    shownLeg = (BlockPos) leg.key;
                }
            }
        }
    }

    private static BlockPos shownLeg;

    /** Every leg of every walking ship to this power (quarters). */
    private static void setAllPower(int quarters) {
        ServerLevel l = Minecraft.getInstance().getSingleplayerServer().overworld();
        for (var e : com.example.aeronautics_ik.locomotion.sable.ShipWalker.all().entrySet())
            for (var leg : e.getValue().locomotion().legs())
                if (l.getBlockEntity((BlockPos) leg.key) instanceof LegController c) c.configure(c.legConfig().withPower(quarters));
        log("power: every leg set to " + quarters / 4.0 + "x");
    }

    /** Heavy suite: each walking ship's mass, height, motion, balance and how its weight splits over the legs. */
    private static void logLoads() {
        for (var e : com.example.aeronautics_ik.locomotion.sable.ShipWalker.all().entrySet()) {
            var state = com.example.aeronautics_ik.locomotion.sable.SableShip.lastTick(e.getKey());
            if (state == null) continue;
            var loco = e.getValue().locomotion();
            org.joml.Vector3d up = state.up();
            double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.dot(state.shipUp())))));
            double weight = loco.weight(), sum = 0, max = 0;
            int supporting = 0;
            for (double v : loco.loads().values()) { sum += v; max = Math.max(max, v); supporting++; }
            double speed = Math.hypot(state.velocity.x, state.velocity.z);
            StringBuilder legs = new StringBuilder();
            for (var leg : loco.legs()) legs.append(String.format(Locale.ROOT, " %.2f/%.2f", loco.requiredPower().getOrDefault(leg.key, 0.0), leg.spec.power()));
            log(String.format(Locale.ROOT, "  legs need/power:%s", legs));
            log(String.format(Locale.ROOT,
                    "load ship x=%.0f mass=%.0f hull=%.2f tilt=%.1f speed=%.2f strain=%.2f pace=%.2f legs=%d supporting=%d sum/weight=%.2f maxLeg/weight=%.2f I=(%.0f %.0f %.0f)",
                    state.com.x, state.mass, e.getKey().boundingBox().minY() + 60, tilt, speed, loco.strain(), loco.pace(),
                    loco.legs().size(), supporting, weight > 0 ? sum / weight : 0, weight > 0 ? max / weight : 0,
                    state.inertia.m00(), state.inertia.m11(), state.inertia.m22()));
        }
    }

    private static void put(ServerLevel l, BlockPos p, BlockState s) {
        l.setBlock(p, s, Block.UPDATE_CLIENTS);
        PLACED.add(p.immutable());
    }

    private static void leg(ServerLevel l, BlockPos p, BlockState controller, LegConfig cfg) {
        put(l, p, controller);
        if (l.getBlockEntity(p) instanceof LegController c) c.configure(cfg);
    }

    /** A torso (3 wide, 4 tall) on two humanoid hips facing {@code front}, with optional front/back look blocks. */
    private static void robot(ServerLevel l, int x, int y, int z, Direction front, LegConfig cfg, BlockState frontLook, BlockState backLook) {
        BlockState hip = ModBlocks.HUMANOID_BRAIN_CONTROLLER.get().defaultBlockState().setValue(HumanoidBrainControllerBlock.FACING, front);
        Direction side = front.getClockWise();
        for (int s = -1; s <= 1; s += 2) {
            BlockPos h = new BlockPos(x, y, z).relative(side, s);
            leg(l, h, hip, cfg);
            if (frontLook != null) put(l, h.relative(front), frontLook);
            if (backLook != null) put(l, h.relative(front.getOpposite()), backLook);
        }
        for (int s = -1; s <= 1; s++)
            for (int dy = 1; dy <= 4; dy++) put(l, new BlockPos(x, y + dy, z).relative(side, s), Blocks.IRON_BLOCK.defaultBlockState());
    }

    /**
     * A hollow building on legs: floor (netherite if {@code heavy}, else stone), stone-brick walls and roof, an oak
     * mid floor; {@code legs} Brain Controllers in the floor's edge facing out; two gyroscopes (upright + heading)
     * and a Locomotion Core walking it south, all on the roof. Assembled into a ship.
     */
    private static void castle(ServerLevel l, int x0, int y, int z0, int size, int height, int legLen, int widthPx, int legs, boolean heavy) {
        castle(l, x0, y, z0, size, height, legLen, widthPx, legs, heavy, true);
    }

    private static void castle(ServerLevel l, int x0, int y, int z0, int size, int height, int legLen, int widthPx, int legs, boolean heavy, boolean walk) {
        BlockState floor = (heavy ? Blocks.NETHERITE_BLOCK : Blocks.STONE).defaultBlockState();
        BlockState wall = Blocks.STONE_BRICKS.defaultBlockState();
        int top = y + height;
        for (int dx = 0; dx < size; dx++)
            for (int dz = 0; dz < size; dz++) {
                put(l, new BlockPos(x0 + dx, y, z0 + dz), floor);
                put(l, new BlockPos(x0 + dx, top, z0 + dz), wall);
                if (dx > 0 && dz > 0 && dx < size - 1 && dz < size - 1) put(l, new BlockPos(x0 + dx, y + height / 2, z0 + dz), Blocks.OAK_PLANKS.defaultBlockState());
                if (dx == 0 || dz == 0 || dx == size - 1 || dz == size - 1)
                    for (int h = 1; h < height; h++) put(l, new BlockPos(x0 + dx, y + h, z0 + dz), wall);
            }
        LegConfig cfg = new LegConfig(legLen, 4, widthPx, 0, FootType.CLAW);
        BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState();
        int c = size / 2, off = legs > 4 ? size / 4 : 0;
        for (int s2 = -1; s2 <= 1; s2 += 2) {
            for (int k = (legs > 4 ? -1 : 0); k <= (legs > 4 ? 1 : 0); k += 2) {
                int o = c + k * off;
                leg(l, new BlockPos(x0 + (s2 < 0 ? 0 : size - 1), y, z0 + o), brain.setValue(BrainControllerBlock.FACING, s2 < 0 ? Direction.WEST : Direction.EAST), cfg);
                leg(l, new BlockPos(x0 + o, y, z0 + (s2 < 0 ? 0 : size - 1)), brain.setValue(BrainControllerBlock.FACING, s2 < 0 ? Direction.NORTH : Direction.SOUTH), cfg);
            }
        }
        // Roof: gyros either side of their redstone block; the core walks south, powered from above.
        BlockPos gyroPower = new BlockPos(x0 + c, top + 1, z0 + c - 2);
        put(l, gyroPower, Blocks.REDSTONE_BLOCK.defaultBlockState());
        for (int s2 = -1; s2 <= 1; s2 += 2) {
            BlockPos g = gyroPower.offset(s2, 0, 0);
            put(l, g, ModBlocks.ADVANCED_GYROSCOPE.get().defaultBlockState().setValue(com.example.aeronautics_ik.block.AdvancedGyroscopeBlock.POWERED, true));
            if (l.getBlockEntity(g) instanceof com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity be) be.setConfig(s2 < 0 ? 0 : 1, 1.0f);
        }
        put(l, new BlockPos(x0 + c, top + 1, z0 + c + 2), ModBlocks.GAIT_CLOCK.get().defaultBlockState().setValue(GaitClockBlock.FACING, Direction.NORTH));
        if (walk) put(l, new BlockPos(x0 + c, top + 2, z0 + c + 2), Blocks.REDSTONE_BLOCK.defaultBlockState());
        PLACED.clear();
        command(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x0, y, z0, x0 + size - 1, top + 2, z0 + size - 1));
    }

    /** A 5 x 5 iron platform on four Brain Controllers (one per side, legs 5), a Locomotion Core on a redstone block. */
    private static void insectShip(ServerLevel l, int x, int y, int z) {
        BlockState iron = Blocks.IRON_BLOCK.defaultBlockState();
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) put(l, new BlockPos(x + dx, y, z + dz), iron);
        LegConfig cfg = new LegConfig(5, 1, 0, 0, FootType.CLAW);
        BlockState brain = ModBlocks.BRAIN_CONTROLLER.get().defaultBlockState();
        leg(l, new BlockPos(x + 2, y, z), brain.setValue(BrainControllerBlock.FACING, Direction.EAST), cfg);
        leg(l, new BlockPos(x - 2, y, z), brain.setValue(BrainControllerBlock.FACING, Direction.WEST), cfg);
        leg(l, new BlockPos(x, y, z + 2), brain.setValue(BrainControllerBlock.FACING, Direction.SOUTH), cfg);
        leg(l, new BlockPos(x, y, z - 2), brain.setValue(BrainControllerBlock.FACING, Direction.NORTH), cfg);
        put(l, new BlockPos(x, y, z), Blocks.REDSTONE_BLOCK.defaultBlockState());   // under the core: sit
        put(l, new BlockPos(x, y + 1, z), ModBlocks.GAIT_CLOCK.get().defaultBlockState().setValue(GaitClockBlock.FACING, Direction.NORTH));
        PLACED.clear();
        command(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x - 2, y, z - 2, x + 2, y + 1, z + 2));
    }

    /** The humanoid robot with its two gyroscopes, and a Locomotion Core on its chest sitting on a redstone block. */
    private static void sittingRobot(ServerLevel l, int x, int y, int z) {
        robot(l, x, y, z, Direction.SOUTH, LegConfig.DEFAULT.withLength(6), null, null);
        put(l, new BlockPos(x, y + 5, z), Blocks.IRON_BLOCK.defaultBlockState());
        put(l, new BlockPos(x, y + 6, z), Blocks.REDSTONE_BLOCK.defaultBlockState());
        for (int s = -1; s <= 1; s += 2) {
            BlockPos g = new BlockPos(x + s, y + 6, z);
            put(l, g, ModBlocks.ADVANCED_GYROSCOPE.get().defaultBlockState()
                    .setValue(com.example.aeronautics_ik.block.AdvancedGyroscopeBlock.POWERED, true));
            if (l.getBlockEntity(g) instanceof com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity be) be.setConfig(s < 0 ? 0 : 1, 1.0f);
        }
        put(l, new BlockPos(x, y + 2, z - 1), Blocks.REDSTONE_BLOCK.defaultBlockState());   // under the core: sit
        put(l, new BlockPos(x, y + 3, z - 1), ModBlocks.GAIT_CLOCK.get().defaultBlockState().setValue(GaitClockBlock.FACING, Direction.NORTH));
        PLACED.clear();
        command(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x - 1, y, z - 1, x + 1, y + 6, z));
    }

    /** On every walking ship: the block under its Locomotion Core becomes redstone (sit) or iron (released). */
    private static void setSitSignal(ServerLevel l, boolean on) {
        for (var e : com.example.aeronautics_ik.locomotion.sable.ShipWalker.all().entrySet()) {
            for (var leg : e.getValue().locomotion().legs()) {
                BlockPos a = (BlockPos) leg.key;
                for (BlockPos p : BlockPos.betweenClosed(a.offset(-6, -6, -6), a.offset(6, 6, 6))) {
                    if (l.getBlockState(p).is(ModBlocks.GAIT_CLOCK.get())) {
                        l.setBlock(p.below(), (on ? Blocks.REDSTONE_BLOCK : Blocks.IRON_BLOCK).defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
                break;
            }
        }
        log("sit signal " + (on ? "ON" : "OFF") + " at tick " + l.getGameTime());
    }

    /** A walking humanoid ship on the ground: hips 4.5 above it (standing height of 6-block legs), walking south. */
    private static void walker(ServerLevel l, int x, boolean gyros, boolean walk) {
        int y = -56;   // superflat ground top is y = -61, standing on -60; hip centre -55.5 is 4.5 above
        robot(l, x, y, 0, Direction.SOUTH, LegConfig.DEFAULT.withLength(6), null, null);
        if (walk) put(l, new BlockPos(x, y + 5, 0), ModBlocks.GAIT_CLOCK.get().defaultBlockState().setValue(GaitClockBlock.FACING, Direction.NORTH));
        else put(l, new BlockPos(x, y + 5, 0), Blocks.IRON_BLOCK.defaultBlockState());
        put(l, new BlockPos(x, y + 6, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
        if (gyros) {
            // Either side of the redstone block, so both are powered: left upright (Gyroscope), right heading (Damper).
            for (int s = -1; s <= 1; s += 2) {
                BlockPos g = new BlockPos(x + s, y + 6, 0);
                put(l, g, ModBlocks.ADVANCED_GYROSCOPE.get().defaultBlockState()
                        .setValue(com.example.aeronautics_ik.block.AdvancedGyroscopeBlock.POWERED, true));
                if (l.getBlockEntity(g) instanceof com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity be) {
                    be.setConfig(s < 0 ? 0 : 1, 1.0f);
                }
            }
        }
        PLACED.clear();   // it becomes a ship
        command(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x - 1, y, 0, x + 1, y + 6, 0));
    }

    // ── Placement (server thread) ───────────────────────────────────────────────

    private static void box(ServerLevel l, BlockState s, int x0, int y0, int z0, int w, int h, int d, int spacing) {
        for (int x = 0; x < w; x++)
            for (int y = 0; y < h; y++)
                for (int z = 0; z < d; z++) {
                    BlockPos p = new BlockPos(x0 + x * spacing, y0 + y * spacing, z0 + z * spacing);
                    l.setBlock(p, s, Block.UPDATE_CLIENTS);
                    PLACED.add(p);
                }
    }

    private static void ship(ServerLevel l, BlockState s, int x0, int y0, int z0, int w, int h, int d) {
        box(l, s, x0, y0, z0, w, h, d, 1);
        PLACED.clear();   // they move into the ship; nothing to clear in the world afterwards
        command(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d",
                x0, y0, z0, x0 + w - 1, y0 + h - 1, z0 + d - 1));
    }

    private static void clear(ServerLevel l) {
        for (BlockPos p : PLACED) l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        PLACED.clear();
    }

    private static void command(MinecraftServer server, String cmd) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
    }

    // ── Driver ──────────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (!worldRequested && mc.screen instanceof TitleScreen) {
            worldRequested = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(260);
            mc.options.renderDistance().set(12);
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("aik_bench_" + System.currentTimeMillis(),
                    new LevelSettings("aik_bench", GameType.SPECTATOR, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0L, false, false),
                    ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    mc.screen);
            return;
        }
        MinecraftServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) return;

        if (step == -1) {
            plan();
            step = 0;
            timer = 0;
            server.execute(() -> {
                command(server, "time set noon");
                command(server, String.format(Locale.ROOT, "tp @a %d %d %d 0 0", CAM_X, CAM_Y, CAM_Z));
            });
            timer = -100;   // let the spawn chunks load
            return;
        }
        if (step >= STEPS.size()) return;
        timer++;
        if (timer > 2 && mc.player != null) pinCamera(mc, STEPS.get(step).camera);   // the real mouse can't turn it
        if ((SUITE.equals("heavy") || SUITE.equals("extreme") || SUITE.equals("lopsided")) && timer % 20 == 0) server.execute(RenderBenchmark::logLoads);
        if ((SUITE.equals("legs") || SUITE.equals("shadows") || SUITE.equals("sit"))
                && (STEPS.get(step).name.contains("ship") || !SUITE.equals("legs")) && (timer % (SUITE.equals("sit") ? 10 : 20) == 0 || (SUITE.equals("shadows") && step == 0 && timer < 60 && timer % 2 == 0))) {
            int t = timer;
            server.execute(() -> logWalkers(t));
        }
        if (climbSuite() && timer > 0) {
            int t = timer;
            String name = STEPS.get(step).name;
            server.execute(() -> ClimbBench.tick(t, name.substring(name.indexOf(' ') + 1).replace(' ', '_')));
        }
        if (SUITE.equals("renderreach") && timer > 0 && step < 2) {
            int t = timer;
            server.execute(() -> TurretBench.orbit(server.overworld(), t, 6, 41, 6));
        }
        if ((SUITE.equals("turrets") || SUITE.equals("longrange")) && timer > 0) {
            int t = timer;
            String name = STEPS.get(step).name;
            server.execute(() -> {
                if (name.contains("crossing")) TurretBench.moveCrosser(server.overworld(), t);
                if (name.contains("rolling") && t % 4 == 0) TurretBench.rollShip(server.overworld());
                if (name.contains("power cut") && t == 100) TurretBench.cutPower(server.overworld());
                if (name.contains("in hand") && t > 20) TurretBench.useCoilWeapon(server.overworld(), t);
                if (t % 40 == 0) TurretBench.report(server, t, name, name.contains("forty") ? new Vec3(410, 20, 10) : new Vec3(TurretBench.X, TurretBench.Y, TurretBench.Z));
            });
        }
        if (timer == 0) {
            Step s = STEPS.get(step);
            Runnable placeIt = () -> {
                ServerLevel l = server.overworld();
                clear(l);   // world blocks of the last step (ships keep theirs: they're no longer in PLACED)
                s.setup.run(l);
                command(server, "tp @a " + s.camera);
                command(server, "time set " + s.time);
            };
            server.execute(placeIt);
            log("step " + (step + 1) + "/" + STEPS.size() + ": " + s.name);
        } else if (timer == SETTLE_TICKS && SUITE.equals("lopsided") && STEPS.get(step).name.contains("screen") && shownLeg != null
                && mc.level.getBlockEntity(shownLeg) instanceof com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity be) {
            mc.setScreen(new com.example.aeronautics_ik.client.BrainControllerScreen(shownLeg, be.legConfig(), (float) be.legLength()));
            FRAMES.clear();
            lastFrame = 0;
            measuring = true;
        } else if (timer == SETTLE_TICKS && SUITE.equals("turrets") && STEPS.get(step).name.contains("screen")) {
            BlockPos at = new BlockPos(TurretBench.X, TurretBench.Y, TurretBench.Z);
            mc.setScreen(new com.example.aeronautics_ik.client.TurretConfigScreen(new com.example.aeronautics_ik.network.OpenTurretConfigPacket(at, 2, 45f, 15f, true), com.example.aeronautics_ik.turret.TurretType.LASER));
            measuring = true;
        } else if (timer == SETTLE_TICKS) {
            if (mc.screen instanceof com.example.aeronautics_ik.client.TurretConfigScreen) mc.setScreen(null);
            FRAMES.clear();
            lastFrame = 0;
            measuring = true;
            com.example.aeronautics_ik.client.RenderReach.drawn = 0;
            LAST_FOOT.clear();   // compare frames within this window only
            LAST_STEP.clear();
            centresBefore = SuperconductorField.shipCentres();
        } else if (timer == SETTLE_TICKS + MEASURE_TICKS) {
            measuring = false;
            record(STEPS.get(step));
            // Proof of what was on screen: screenshots/aik_<suite>_NN.png, taken once the next frame is complete (with a
            // shader pack the main target only holds the final image after the frame's last pass).
            pendingShot = String.format(Locale.ROOT, "aik_%s_%02d.png", SUITE.equals("true") ? "bench" : SUITE, step + 1);
            step++;
            timer = -1;
            if (step >= STEPS.size()) finish(mc);
        }
    }

    /** Holds the camera at a step's {@code /tp} spot ("x y z yaw pitch", block coordinates centred like /tp). */
    private static void pinCamera(Minecraft mc, String camera) {
        String[] c = camera.trim().split(" +");
        double x = Integer.parseInt(c[0]) + 0.5, y = Double.parseDouble(c[1]), z = Integer.parseInt(c[2]) + 0.5;
        mc.player.moveTo(x, y, z, Float.parseFloat(c[3]), Float.parseFloat(c[4]));
        mc.player.setDeltaMovement(0, 0, 0);
    }

    private static String pendingShot;

    @SubscribeEvent
    public static void onFrameEnd(RenderFrameEvent.Post event) {
        if (!ENABLED || pendingShot == null) return;
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.Screenshot.grab(mc.gameDirectory, pendingShot, mc.getMainRenderTarget(), msg -> {});
        pendingShot = null;
    }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        if (!ENABLED || !measuring) return;
        long now = System.nanoTime();
        if (lastFrame != 0) FRAMES.add(now - lastFrame);
        if (SUITE.equals("smooth")) sampleFeet(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        lastFrame = now;
    }

    // ── Foot smoothness (the "smooth" suite) ────────────────────────────────────
    private static final java.util.Map<BlockPos, Vec3> LAST_FOOT = new java.util.HashMap<>();
    private static final java.util.Map<BlockPos, Vec3> LAST_STEP = new java.util.HashMap<>();
    private static int footFrames, footReversals;
    private static double footMaxJump, footPath;

    /** Per frame: how each stepping foot moved since the last frame. A foot going back along its own path is a stutter. */
    private static void sampleFeet(float pt) {
        for (var e : com.example.aeronautics_ik.client.ClientLegs.snapshot().entrySet()) {
            var v = e.getValue();
            org.joml.Vector3d f = v.foot(pt);
            if (f == null) continue;
            Vec3 foot = new Vec3(f.x, f.y, f.z);
            Vec3 last = LAST_FOOT.put(e.getKey(), foot);
            if (last == null || !v.stepping()) {
                LAST_STEP.remove(e.getKey());
                continue;
            }
            sampleLight(f);
            Vec3 d = foot.subtract(last);
            double len = d.length();
            footFrames++;
            footPath += len;
            footMaxJump = Math.max(footMaxJump, len);
            Vec3 prev = LAST_STEP.put(e.getKey(), d);
            if (prev != null && len > 1e-4 && prev.length() > 1e-4 && d.dot(prev) < 0) footReversals++;
        }
    }

    private static int lightFrames, oldInGround, oldDark, newDark;

    /** The foot's light the old way (one sample at the ankle) and the new way (open space above a solid block). */
    private static void sampleLight(org.joml.Vector3d foot) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos at = BlockPos.containing(foot.x, foot.y, foot.z);
        boolean inGround = mc.level.getBlockState(at).isSolidRender(mc.level, at);
        int old = net.minecraft.client.renderer.LevelRenderer.getLightColor(mc.level, at);
        int now = com.example.aeronautics_ik.client.LegMesh.light(mc.level, null, new org.joml.Vector3d(), foot, foot);
        lightFrames++;
        if (inGround) oldInGround++;
        if (((old >> 20) & 15) < 4 && ((old >> 4) & 15) < 4) oldDark++;
        if (((now >> 20) & 15) < 4 && ((now >> 4) & 15) < 4) newDark++;
    }

    private static void record(Step s) {
        long[] f = FRAMES.stream().mapToLong(Long::longValue).sorted().toArray();
        double total = Arrays.stream(f).sum() / 1e6;
        double avg = f.length == 0 ? 0 : total / f.length;
        double p95 = f.length == 0 ? 0 : f[(int) Math.min(f.length - 1, Math.floor(f.length * 0.95))] / 1e6;
        double worst = f.length == 0 ? 0 : f[f.length - 1] / 1e6;
        double fps = avg == 0 ? 0 : 1000 / avg;
        List<Vec3> after = SuperconductorField.shipCentres();
        double drift = 0;
        for (int i = 0; i < Math.min(after.size(), centresBefore.size()); i++) drift = Math.max(drift, after.get(i).distanceTo(centresBefore.get(i)));
        String line = String.format(Locale.ROOT,
                "%-72s blocks %5d | %6.1f fps | avg %6.2f ms | p95 %6.2f ms | worst %7.2f ms | ships %d, tracked %d, arcs %d, drift %.1f",
                s.name, s.blocks, fps, avg, p95, worst, SuperconductorField.ships(), SuperconductorField.tracked(), SuperconductorField.arcs(), drift);
        if (SUITE.equals("renderreach")) {
            line += String.format(Locale.ROOT, " | models drawn per frame %.1f", f.length == 0 ? 0 : (double) com.example.aeronautics_ik.client.RenderReach.drawn / f.length);
        }
        if (SUITE.equals("smooth")) {
            line += String.format(Locale.ROOT, " | foot light samples %d: old in ground %d, old dark %d, new dark %d", lightFrames, oldInGround, oldDark, newDark);
            lightFrames = oldInGround = oldDark = newDark = 0;
            line += String.format(Locale.ROOT, " | stepping-foot frames %d, reversals %d (%.1f%%), max jump %.3f, mean %.4f",
                    footFrames, footReversals, footFrames == 0 ? 0 : 100.0 * footReversals / footFrames, footMaxJump,
                    footFrames == 0 ? 0 : footPath / footFrames);
            footFrames = footReversals = 0;
            footMaxJump = footPath = 0;
        }
        RESULTS.add(line);
        log(line);
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (Vec3 c : after) {
            log(String.format(Locale.ROOT, "   ship centre %.1f %.1f %.1f, %.1f blocks from the camera", c.x, c.y, c.z, c.distanceTo(cam)));
        }
    }

    private static void finish(Minecraft mc) {
        Minecraft m = Minecraft.getInstance();
        String header = String.format(Locale.ROOT, "Aeronautics render benchmark  window %dx%d  render distance %d  renderer %s%n",
                m.getWindow().getWidth(), m.getWindow().getHeight(), m.options.renderDistance().get(),
                net.neoforged.fml.ModList.get().isLoaded("sodium") ? "Sodium" : "vanilla");
        try {
            Files.writeString(Path.of("aik_bench_" + (SUITE.equals("true") ? "perf" : SUITE) + ".txt"), header + String.join(System.lineSeparator(), RESULTS) + System.lineSeparator());
        } catch (IOException e) {
            log("could not write aik_bench.txt: " + e);
        }
        log("done");
        mc.stop();
    }

    private static void log(String s) {
        AeronauticsIK.LOGGER.info("[aik-bench] {}", s);
    }
}
