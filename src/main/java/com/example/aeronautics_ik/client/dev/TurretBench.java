package com.example.aeronautics_ik.client.dev;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.TurretBlock;
import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import com.example.aeronautics_ik.client.TurretAudio;
import com.example.aeronautics_ik.entity.PlasmaBoltEntity;
import com.example.aeronautics_ik.item.CoilWeaponItem;
import com.example.aeronautics_ik.registry.ModBlocks;
import com.example.aeronautics_ik.registry.ModItems;
import com.example.aeronautics_ik.turret.TargetFilter;
import com.example.aeronautics_ik.turret.TurretAim;
import com.example.aeronautics_ik.turret.TurretMount;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Development-only test of the turrets in a real world, driven by {@link RenderBenchmark}: {@code gradlew runTurrets}, or
 * {@code -Daeronautics_ik.bench=turrets} on any instance with the jar. Builds each scenario from the integrated server
 * and logs lines starting {@code [aik-bench] turret} with the aim error, what each is doing and what it has done.
 */
final class TurretBench {

    /** Centre of the ground scenarios. */
    static final int X = 0, Y = 25, Z = 0;
    private static final List<BlockPos> ROOM = new ArrayList<>();
    private static long tickNanos;
    private static int tickSamples;

    private TurretBench() {}

    // ── Building blocks ─────────────────────────────────────────────────────

    /** A turret, then its redstone: placed in that order so the signal really arrives through neighbour updates. */
    static void turret(BiConsumer<BlockPos, BlockState> put, ServerLevel l, Block block, BlockPos pos, Direction up, boolean powered) {
        put.accept(pos, block.defaultBlockState().setValue(TurretBlock.FACING, up));
        BlockPos below = pos.relative(up.getOpposite());
        put.accept(below, Blocks.IRON_BLOCK.defaultBlockState());
        if (powered) {
            l.setBlock(below, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static TurretBlockEntity be(ServerLevel l, BlockPos pos) {
        return (TurretBlockEntity) l.getBlockEntity(pos);
    }

    static void husk(MinecraftServer server, double x, double y, double z) {
        cmd(server, String.format(Locale.ROOT, "summon husk %.1f %.1f %.1f {NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Silent:1b,"
                + "attributes:[{id:\"minecraft:generic.max_health\",base:5000}],Health:5000f}", x, y, z));
    }

    private static void cow(MinecraftServer server, double x, double y, double z) {
        cmd(server, String.format(Locale.ROOT, "summon cow %.1f %.1f %.1f {NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Silent:1b}", x, y, z));
    }

    private static void cmd(MinecraftServer server, String c) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c);
    }

    static void reset(ServerLevel l) {
        cmd(l.getServer(), "difficulty easy");
        cmd(l.getServer(), "kill @e[type=!player]");
    }

    // ── Scenarios ───────────────────────────────────────────────────────────

    /** One turret on each of the six faces, all with the target on their outward side. */
    static void sixFaces(ServerLevel l, BiConsumer<BlockPos, BlockState> put, Block block, int d) {
        reset(l);
        turret(put, l, block, new BlockPos(X + 3, Y - d, Z + 2), Direction.UP, true);
        turret(put, l, block, new BlockPos(X - 3, Y + d, Z + 2), Direction.DOWN, true);
        turret(put, l, block, new BlockPos(X + 3, Y + 2, Z + d), Direction.NORTH, true);
        turret(put, l, block, new BlockPos(X - 3, Y + 2, Z - d), Direction.SOUTH, true);
        turret(put, l, block, new BlockPos(X + d, Y + 2, Z - 3), Direction.WEST, true);
        turret(put, l, block, new BlockPos(X - d, Y - 2, Z + 3), Direction.EAST, true);
        husk(l.getServer(), X + 0.5, Y, Z + 0.5);
    }

    /** Nothing to shoot: each weapon must still fire forward. */
    static void noTarget(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(X - 6, Y, Z), Direction.UP, true);
        turret(put, l, ModBlocks.LASER_TURRET.get(), new BlockPos(X, Y, Z), Direction.UP, true);
        turret(put, l, ModBlocks.COIL_TURRET.get(), new BlockPos(X + 6, Y, Z), Direction.UP, true);
    }

    /** Signal from the side does nothing; categories decide; a powered turret stops when the signal goes. */
    static void rules(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        // A: signal from the side only.
        BlockPos a = new BlockPos(X - 9, Y, Z);
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), a, Direction.UP, false);
        put.accept(a.east(), Blocks.IRON_BLOCK.defaultBlockState());
        l.setBlock(a.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        // B: default settings, only a cow in sight. C: animals on.
        BlockPos b = new BlockPos(X - 3, Y, Z), c = new BlockPos(X + 3, Y, Z);
        turret(put, l, ModBlocks.LASER_TURRET.get(), b, Direction.UP, true);
        turret(put, l, ModBlocks.LASER_TURRET.get(), c, Direction.UP, true);
        be(l, b).applyConfig(TargetFilter.DEFAULT, 90, 0, false);
        be(l, c).applyConfig(TargetFilter.ANIMALS, 90, 0, false);
        cow(l.getServer(), X, Y + 8, Z + 0.5);
    }

    /** Takes the power off turret C of {@link #rules}. */
    static void cutPower(ServerLevel l) {
        log("cutting power to the turret at x=" + (X + 3));
        l.setBlock(new BlockPos(X + 3, Y - 1, Z), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** The hand-held Coil Weapon, used through its real item code, against a husk straight ahead of the player. */
    static void handHeld(ServerLevel l) {
        reset(l);
        husk(l.getServer(), X + 0.5, Y - 1, Z + 6.5);
    }

    static void useCoilWeapon(ServerLevel l, int t) {
        ServerPlayer p = l.getServer().getPlayerList().getPlayers().get(0);
        ItemStack gun = new ItemStack(ModItems.COIL_WEAPON.get());
        int found = CoilWeaponItem.findTargets(p).size();
        ModItems.COIL_WEAPON.get().onUseTick(l, p, gun, 72000 - t);
        if (t % 40 == 0) log("t=" + t + " coil weapon in hand: findTargets=" + found);
    }

    /** Places a turret the way a player does, clicking a face, and reports the facing and forward it got. */
    static void place(ServerLevel l, BlockPos clicked, Direction face, String where) {
        ServerPlayer p = l.getServer().getPlayerList().getPlayers().get(0);
        ItemStack stack = new ItemStack(ModItems.PLASMA_TURRET.get());
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(clicked).relative(face, 0.5), face, clicked, false);
        ((BlockItem) stack.getItem()).place(new BlockPlaceContext(l, p, InteractionHand.MAIN_HAND, stack, hit));
        BlockPos pos = clicked.relative(face);
        if (!(l.getBlockEntity(pos) instanceof TurretBlockEntity t)) {
            log(where + ": placing failed at " + pos);
            return;
        }
        TurretMount m = TurretMount.of(l, pos, t.frame());
        Vec3 forward = m.toWorld(TurretAim.direction(t.targeting().restYaw(), 0));
        Vec3 up = m.toWorld(new org.joml.Vector3d(0, 1, 0));
        Vec3 look = p.getLookAngle();
        Vec3 flat = look.subtract(up.scale(look.dot(up))).normalize();
        log(String.format(Locale.ROOT, "%s: placed up=%s owner=%s rest yaw %.1f, forward vs the look flattened onto the mount: %.2f degrees apart",
                where, t.getBlockState().getValue(TurretBlock.FACING), p.getUUID().equals(t.targeting().owner()), t.targeting().restYaw(),
                Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, forward.dot(flat)))))));
    }

    static void placeOnGround(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        BlockPos wall = new BlockPos(X, Y, Z);
        put.accept(wall, Blocks.IRON_BLOCK.defaultBlockState());
        for (Direction d : Direction.values()) {
            place(l, wall, d, "ground " + d);
            putRemoved(put, wall.relative(d));
        }
    }

    private static void putRemoved(BiConsumer<BlockPos, BlockState> put, BlockPos p) {
        put.accept(p, Blocks.AIR.defaultBlockState());
    }

    /** On the tilted ship: clicks the deck beside the first deck turret found, in ship coordinates. */
    static void placeOnShip(ServerLevel l, Vec3 around) {
        for (TurretBlockEntity t : allTurrets(l, new AABB(around, around).inflate(1))) {
            if (t.getBlockState().getValue(TurretBlock.FACING) == Direction.UP) {
                place(l, t.getBlockPos().below().east(2), Direction.UP, "ship deck");
                return;
            }
        }
        log("ship deck: no turret found");
    }

    static BlockPos firstTurret(ServerLevel l, Vec3 around) {
        List<TurretBlockEntity> all = allTurrets(l, new AABB(around, around).inflate(30));
        return all.isEmpty() ? null : all.get(0).getBlockPos();
    }

    /** The explosive and incendiary beams on walls. */
    static void beams(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        BlockPos e = new BlockPos(X - 8, Y, Z), f = new BlockPos(X + 8, Y, Z);
        for (int x = -3; x <= 3; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = 0; z < 3; z++) {
                    put.accept(new BlockPos(e.getX() + x, Y + y, Z - 16 - z), Blocks.DIRT.defaultBlockState());
                    put.accept(new BlockPos(f.getX() + x, Y + y, Z - 16 - z), Blocks.OAK_PLANKS.defaultBlockState());
                }
            }
        }
        turret(put, l, ModBlocks.LASER_TURRET.get(), e, Direction.UP, false);
        turret(put, l, ModBlocks.LASER_TURRET.get(), f, Direction.UP, false);
        be(l, e).applyConfig(TargetFilter.DEFAULT, 0, 0, true);
        be(l, f).applyConfig(TargetFilter.DEFAULT, 0, 0, false);
        l.setBlock(e.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        l.setBlock(f.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Turrets on one block each, unpowered: nothing but the block behind them, so the overhang can be seen from there. */
    static void baseOnGround(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(X, Y + 1, Z), Direction.UP, false);
        turret(put, l, ModBlocks.LASER_TURRET.get(), new BlockPos(X + 6, Y, Z), Direction.EAST, false);
        turret(put, l, ModBlocks.COIL_TURRET.get(), new BlockPos(X - 6, Y, Z), Direction.WEST, false);
        put.accept(new BlockPos(X - 4, Y + 1, Z + 7), Blocks.DIRT.defaultBlockState());     // and with no block: the whole underside
        put.accept(new BlockPos(X - 4, Y + 2, Z + 7), ModBlocks.PLASMA_TURRET.get().defaultBlockState());
        put.accept(new BlockPos(X - 4, Y + 1, Z + 7), Blocks.AIR.defaultBlockState());
    }

    /** The same on a tilted little ship. */
    static void baseOnShip(ServerLevel l, int x, int y, int z) {
        reset(l);
        BiConsumer<BlockPos, BlockState> put = (p, s) -> l.setBlock(p, s, Block.UPDATE_CLIENTS);
        put.accept(new BlockPos(x + 1, y, z), Blocks.IRON_BLOCK.defaultBlockState());
        turret(put, l, ModBlocks.LASER_TURRET.get(), new BlockPos(x, y + 1, z), Direction.UP, false);
        turret(put, l, ModBlocks.COIL_TURRET.get(), new BlockPos(x + 2, y, z), Direction.EAST, false);
        cmd(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x, y, z, x + 2, y + 1, z));
        cmd(l.getServer(), "sable paused true");
        cmd(l.getServer(), "sable physics rotation @e set axis 0 0 1 20");
    }

    /** What the game baked: per mount face, how many base quads each direction's culling can hide. */
    static void logCulling() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var rand = net.minecraft.util.RandomSource.create();
        for (Direction up : Direction.values()) {
            BlockState s = ModBlocks.PLASMA_TURRET.get().defaultBlockState().setValue(TurretBlock.FACING, up);
            var model = mc.getBlockRenderer().getBlockModel(s);
            StringBuilder b = new StringBuilder();
            for (Direction d : Direction.values()) {
                int n = model.getQuads(s, d, rand).size();
                if (n > 0) b.append(' ').append(d).append('=').append(n);
            }
            log("base mounted " + up + ": always drawn " + model.getQuads(s, null, rand).size() + ", culled with a neighbour:" + b);
        }
    }

    /** One turret alone against one mob far past its old range, so the only thing it can be hitting is that mob. */
    static void longRange(ServerLevel l, BiConsumer<BlockPos, BlockState> put, Block block, int distance) {
        reset(l);
        turret(put, l, block, new BlockPos(X, Y, Z), Direction.UP, true);
        husk(l.getServer(), X + 0.5, Y + 1, Z + distance);
    }

    /** No target, pointing outwards: bolts must burn out at the end of the ticking world, not pile up there. */
    static void burnOut(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(X, Y, Z), Direction.UP, true);
    }

    /** A ship with coils, lifts and turrets, tracking something that circles, for the distance checks. */
    static void reachShip(ServerLevel l, int x0, int y0, int z0) {
        reset(l);
        BiConsumer<BlockPos, BlockState> put = (p, s) -> l.setBlock(p, s, Block.UPDATE_CLIENTS);
        for (int x = 0; x < 13; x++) for (int z = 0; z < 13; z++) put.accept(new BlockPos(x0 + x, y0, z0 + z), Blocks.IRON_BLOCK.defaultBlockState());
        for (int i = 0; i < 4; i++) {
            int x = x0 + 1 + i * 3;
            put.accept(new BlockPos(x, y0 + 1, z0 + 1), ModBlocks.ELECTRO_LIFT_COIL.get().defaultBlockState());
            put.accept(new BlockPos(x, y0 + 1, z0 + 11), ModBlocks.HEAVY_ELECTRO_LIFT.get().defaultBlockState());
            turret(put, l, i % 2 == 0 ? ModBlocks.LASER_TURRET.get() : ModBlocks.PLASMA_TURRET.get(), new BlockPos(x, y0 + 1, z0 + 6), Direction.UP, true);
        }
        cmd(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x0, y0, z0, x0 + 12, y0 + 2, z0 + 12));
        cmd(l.getServer(), "sable paused true");
        cmd(l.getServer(), "sable physics rotation @e set axis 1 0 0.3 12");
        husk(l.getServer(), x0 + 6, y0 + 14, z0 + 6);
    }

    static void orbit(ServerLevel l, int tick, int x, int y, int z) {
        for (Husk h : l.getEntitiesOfClass(Husk.class, new AABB(x - 40, y - 40, z - 40, x + 40, y + 40, z + 40))) {
            h.setPos(x + 16 * Math.cos(tick * 0.05), y + 14, z + 16 * Math.sin(tick * 0.05));
        }
    }

    /** The three items as they look in an inventory slot. */
    static void items(ServerLevel l) {
        reset(l);
        int x = X - 2;
        for (String id : List.of("plasma_turret", "laser_turret", "coil_turret")) {
            cmd(l.getServer(), String.format(Locale.ROOT, "summon item_display %d %d %d {item:{id:\"aeronautics_ik:%s\",count:1},item_display:\"gui\",Rotation:[180f,0f]}",
                    x, Y + 1, Z + 1, id));
            x += 2;
        }
    }

    /** The enemy these are for, with its own AI, if the Matrix Sentinels mod is installed. */
    static void sentinels(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(X - 5, Y, Z), Direction.UP, true);
        turret(put, l, ModBlocks.LASER_TURRET.get(), new BlockPos(X, Y, Z), Direction.UP, true);
        turret(put, l, ModBlocks.COIL_TURRET.get(), new BlockPos(X + 5, Y, Z), Direction.UP, true);
        cmd(l.getServer(), String.format(Locale.ROOT, "summon matrixsentinels:sentinel %d %d %d", X + 6, Y + 8, Z + 3));
        cmd(l.getServer(), String.format(Locale.ROOT, "summon matrixsentinels:sentinel %d %d %d", X - 18, Y + 14, Z - 12));
    }

    /** A flyer crossing at speed: the plasma turret has to lead it. */
    static void crossing(ServerLevel l, BiConsumer<BlockPos, BlockState> put) {
        reset(l);
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(X, Y - 10, Z), Direction.UP, true);
        husk(l.getServer(), X, Y + 10, Z);
    }

    static void moveCrosser(ServerLevel l, int tick) {
        // Straight runs back and forth, 0.5 blocks a tick, as a flyer passes; 20 blocks out and 20 up.
        double along = Math.abs((tick * 0.5 + 15) % 60 - 30) - 15;
        for (Husk h : l.getEntitiesOfClass(Husk.class, new AABB(X - 60, Y - 60, Z - 60, X + 60, Y + 60, Z + 60))) {
            h.setPos(X + along, Y + 10, Z + 20);
        }
    }

    /** A hull with a turret of each kind on deck and one on its side. */
    static void ship(ServerLevel l, int x0, int y0, int z0) {
        reset(l);
        BiConsumer<BlockPos, BlockState> put = (p, s) -> l.setBlock(p, s, Block.UPDATE_CLIENTS);
        for (int x = 0; x < 13; x++) for (int z = 0; z < 13; z++) put.accept(new BlockPos(x0 + x, y0, z0 + z), Blocks.IRON_BLOCK.defaultBlockState());
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(x0 + 2, y0 + 1, z0 + 6), Direction.UP, true);
        turret(put, l, ModBlocks.LASER_TURRET.get(), new BlockPos(x0 + 6, y0 + 1, z0 + 6), Direction.UP, true);
        turret(put, l, ModBlocks.COIL_TURRET.get(), new BlockPos(x0 + 10, y0 + 1, z0 + 6), Direction.UP, true);
        be(l, new BlockPos(x0 + 2, y0 + 1, z0 + 6)).applyConfig(TargetFilter.ALL, 135, 15, false);   // must survive assembly
        turret(put, l, ModBlocks.PLASMA_TURRET.get(), new BlockPos(x0 + 6, y0, z0 - 1), Direction.NORTH, true);
        cmd(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x0, y0, z0 - 1, x0 + 12, y0 + 2, z0 + 12));
        cmd(l.getServer(), "sable paused true");
        // Roll the ship by hand, so aim is measured on a real tilt, with physics held still.
        cmd(l.getServer(), "sable physics rotation @e set axis 1 0 0.4 28");
        husk(l.getServer(), x0 + 6.5, y0 + 12, z0 + 6.5);     // above deck, out of the coil's reach
        husk(l.getServer(), x0 + 10.5, y0 + 7, z0 + 6.5);     // close to the coil
        husk(l.getServer(), x0 + 6.5, y0 + 1, z0 - 14);       // out past the side-mounted turret
    }

    static void rollShip(ServerLevel l) {
        cmd(l.getServer(), "sable physics rotation @e add axis 0.2 1 0.5 3");
    }

    /** Forty turrets on one ship, all awake, to measure what a tick costs. */
    static void many(ServerLevel l, int x0, int y0, int z0) {
        reset(l);
        BiConsumer<BlockPos, BlockState> put = (p, s) -> l.setBlock(p, s, Block.UPDATE_CLIENTS);
        int n = 0;
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++) put.accept(new BlockPos(x0 + x, y0, z0 + z), Blocks.IRON_BLOCK.defaultBlockState());
        for (int x = 1; x < 20; x += 2) {
            for (int z = 2; z < 20; z += 5) {
                Block b = switch (n++ % 3) {
                    case 0 -> ModBlocks.PLASMA_TURRET.get();
                    case 1 -> ModBlocks.LASER_TURRET.get();
                    default -> ModBlocks.COIL_TURRET.get();
                };
                turret(put, l, b, new BlockPos(x0 + x, y0 + 1, z0 + z), Direction.UP, true);
            }
        }
        cmd(l.getServer(), String.format(Locale.ROOT, "sable assemble area %d %d %d %d %d %d", x0, y0, z0, x0 + 19, y0 + 2, z0 + 19));
        for (int i = 0; i < 6; i++) husk(l.getServer(), x0 + 3 + i * 3, y0 + 14, z0 + 10);
        tickNanos = 0;
        tickSamples = 0;
        log(n + " turrets on one ship");
    }

    // ── Reporting ───────────────────────────────────────────────────────────

    private static List<TurretBlockEntity> allTurrets(ServerLevel l, AABB area) {
        List<TurretBlockEntity> out = new ArrayList<>();
        for (int cx = (int) area.minX >> 4; cx <= (int) area.maxX >> 4; cx++) {
            for (int cz = (int) area.minZ >> 4; cz <= (int) area.maxZ >> 4; cz++) {
                LevelChunk c = l.getChunkSource().getChunkNow(cx, cz);
                if (c != null) collect(c, out);
            }
        }
        SubLevelContainer container = SubLevelContainer.getContainer(l);
        if (container != null) {
            for (SubLevel s : container.getAllSubLevels()) {
                s.getPlot().getLoadedChunks().forEach(h -> {
                    LevelChunk c = h.getChunk();
                    if (c != null) collect(c, out);
                });
            }
        }
        return out;
    }

    private static void collect(LevelChunk c, List<TurretBlockEntity> out) {
        for (BlockEntity e : c.getBlockEntities().values()) {
            if (e instanceof TurretBlockEntity t) out.add(t);
        }
    }

    /** One line per turret, then the mobs. */
    static void report(MinecraftServer server, int t, String step, Vec3 around) {
        ServerLevel l = server.overworld();
        log(String.format(Locale.ROOT, "t=%d audio: loops started %d, one-shots %d, plasma shots %d played %d dropped | %s", t,
                TurretAudio.loopsStarted, TurretAudio.oneShotsStarted, TurretAudio.shotsStarted, TurretAudio.shotsDropped,
                net.minecraft.client.Minecraft.getInstance().getSoundManager().getDebugString()));
        AABB area = new AABB(around, around).inflate(60);
        List<TurretBlockEntity> turrets = allTurrets(l, area);
        if (step.contains("forty")) {
            tickNanos += server.getAverageTickTimeNanos();
            tickSamples++;
            int firing = 0, tracking = 0;
            for (TurretBlockEntity b : turrets) {
                if (b.isFiring()) firing++;
                if (b.targeting().target() != null) tracking++;
            }
            log(String.format(Locale.ROOT, "t=%d turrets %d, firing %d, tracking %d, tick time %.2f ms (mean so far %.2f ms), bolts %d",
                    t, turrets.size(), firing, tracking, server.getAverageTickTimeNanos() / 1e6, tickNanos / 1e6 / tickSamples,
                    l.getEntitiesOfClass(PlasmaBoltEntity.class, area.inflate(60)).size()));
            return;
        }
        for (TurretBlockEntity b : turrets) {
            TurretMount mount = TurretMount.of(l, b.getBlockPos(), b.frame());
            LivingEntity target = b.targeting().target();
            double err = -1;
            if (target != null) {
                Vec3 aim = mount.toWorld(TurretAim.direction(b.targeting().yaw(), b.targeting().pitch()));
                Vec3 to = target.getBoundingBox().getCenter().subtract(mount.pivot()).normalize();
                err = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, aim.dot(to)))));
            }
            log(String.format(Locale.ROOT, "t=%d %s up=%s powered=%s yaw=%.1f pitch=%.1f rest=%.0f/%.0f target=%s aimError=%.2f firing=%s beam=%.1f arcs=%d pivot=%s",
                    t, b.type(), b.getBlockState().getValue(TurretBlock.FACING), b.getBlockState().getValue(TurretBlock.POWERED),
                    b.targeting().yaw(), b.targeting().pitch(), b.targeting().restYaw(), b.targeting().restPitch(),
                    target == null ? "none" : target.getType().toShortString(), err, b.isFiring(), b.beamLength(), b.arcTargets().length,
                    mount.pivot().toString()));
        }
        for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class, area.inflate(150), e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
            log(String.format(Locale.ROOT, "t=%d mob %s health=%.0f onFire=%s", t, e.getType().toShortString(), e.getHealth(), e.isOnFire()));
        }
        log(String.format(Locale.ROOT, "t=%d bolts in flight %d", t, l.getEntitiesOfClass(PlasmaBoltEntity.class, area.inflate(300)).size()));
        if (step.contains("beams")) {
            int dirt = 0, planks = 0, fire = 0;
            for (int x = -12; x <= 12; x++) {
                for (int y = -5; y <= 5; y++) {
                    for (int z = -22; z <= -12; z++) {
                        BlockState s = l.getBlockState(new BlockPos(X + x, Y + y, Z + z));
                        if (s.is(Blocks.DIRT)) dirt++;
                        if (s.is(Blocks.OAK_PLANKS)) planks++;
                        if (s.is(Blocks.FIRE)) fire++;
                    }
                }
            }
            log(String.format(Locale.ROOT, "t=%d walls: dirt %d of 147, planks %d of 147, fire blocks %d", t, dirt, planks, fire));
        }
    }

    private static void log(String s) {
        AeronauticsIK.LOGGER.info("[aik-bench] turret {}", s);
    }
}
