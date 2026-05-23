package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.block.GaitClockBlock;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Gait Controller — direct brain coordinator for procedural walking.
 *
 * ── Discovery ───────────────────────────────────────────────────────────────
 * On load and every 20 ticks the controller scans its four horizontal face
 * neighbours (N/S/E/W) for adjacent {@link BrainControllerBlockEntity} blocks.
 * Up to four brains are discovered and stored in scan order.
 *
 * ── Master switch ────────────────────────────────────────────────────────────
 * A redstone signal arriving on the UP face (from the block above) acts as the
 * master on/off switch.  When off, all linked brains are commanded to hold
 * their planted positions and do nothing.
 *
 * ── Round-robin swing ────────────────────────────────────────────────────────
 * The controller owns a single tick counter.  Each tick it advances the counter.
 * When the counter exceeds {@code swingDuration} ticks AND the body-mass
 * awareness check passes, it advances to the next brain in round-robin order
 * and resets the counter.  Only the currently-active brain receives the SWING
 * signal; every other brain receives PLANTED.
 *
 * ── Body-mass awareness ──────────────────────────────────────────────────────
 * Before advancing the swing to the next brain the controller counts how many
 * brains currently report their leg as planted.  If fewer than half of the
 * total brains are planted the advance is delayed.  This prevents the machine
 * from stumbling by lifting too many legs at once.
 */
public class GaitClockBlockEntity extends BlockEntity {

    // ── Detected brains (runtime, re-scanned every 20 ticks) ─────────────────
    private final List<BlockPos> linkedBrains  = new ArrayList<>();
    private int scanCooldown = 0;

    // ── Gait timing ───────────────────────────────────────────────────────────
    /** Ticks each brain stays in the swing phase (from config phaseTicks[0]). */
    private int swingDuration = 10;
    private int activeSwingIdx  = 0;
    private int ticksInPhase    = 0;

    // ── Config (kept for GUI/NBT compat; only phaseTicks[0] drives swingDuration) ──
    private int       phaseCount   = 2;
    private int[]     phaseTicks   = {10, 10, 10, 10, 10, 10};
    private boolean[] phaseEnabled = {true, true, false, false, false, false};

    public GaitClockBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GAIT_CLOCK.get(), pos, state);
    }

    // ── Server tick ───────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  GaitClockBlockEntity be) {
        // Periodic brain rescan
        if (--be.scanCooldown <= 0) {
            be.scanBrains(level, pos);
            be.scanCooldown = 20;
        }

        // Active whenever brains are found — no external enable signal required.
        // To stop the gait, disassemble the machine or break the GaitClock.
        boolean shouldBeActive = !be.linkedBrains.isEmpty();
        if (state.getValue(GaitClockBlock.ACTIVE) != shouldBeActive)
            level.setBlock(pos, state.setValue(GaitClockBlock.ACTIVE, shouldBeActive), 3);

        // Broadcast all-planted when no brains found
        if (!shouldBeActive) {
            for (BlockPos bp : be.linkedBrains) {
                BrainControllerBlockEntity brain = getBrainAt(level, bp);
                if (brain != null) brain.setGaitPhase(false);
            }
            return;
        }

        int total = be.linkedBrains.size();

        // Body-mass awareness: count how many brains have their leg planted
        int planted = 0;
        for (BlockPos bp : be.linkedBrains) {
            BrainControllerBlockEntity b = getBrainAt(level, bp);
            if (b != null && b.isLegPlanted()) planted++;
        }

        // Advance the timer and potentially rotate to the next brain
        be.ticksInPhase++;
        if (be.ticksInPhase >= be.swingDuration) {
            // Only advance if at least half the brains (rounded up) are planted
            int minPlanted = (total / 2) + 1;
            if (planted >= minPlanted) {
                be.activeSwingIdx = (be.activeSwingIdx + 1) % total;
                be.ticksInPhase   = 0;
            }
            // Otherwise stay — hold the current swing until enough legs settle
        }

        if (be.activeSwingIdx >= total) be.activeSwingIdx = 0;

        // Command each brain: exactly one is in swing, the rest are planted
        for (int i = 0; i < be.linkedBrains.size(); i++) {
            BrainControllerBlockEntity brain = getBrainAt(level, be.linkedBrains.get(i));
            if (brain != null) brain.setGaitPhase(i == be.activeSwingIdx);
        }
    }

    // ── Brain discovery ───────────────────────────────────────────────────────

    private void scanBrains(Level level, BlockPos pos) {
        linkedBrains.clear();
        Direction[] horizontal = {
                Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
        };
        for (Direction dir : horizontal) {
            BlockEntity adj = level.getBlockEntity(pos.relative(dir));
            if (adj instanceof BrainControllerBlockEntity) {
                linkedBrains.add(adj.getBlockPos().immutable());
            }
        }
        // Reset swing index if it's now out of range
        if (!linkedBrains.isEmpty() && activeSwingIdx >= linkedBrains.size()) {
            activeSwingIdx = 0;
            ticksInPhase   = 0;
        }
    }

    private static BrainControllerBlockEntity getBrainAt(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof BrainControllerBlockEntity b ? b : null;
    }

    // ── Config ────────────────────────────────────────────────────────────────

    public int       getPhaseCount()   { return phaseCount; }
    public int[]     getPhaseTicks()   { return phaseTicks.clone(); }
    public boolean[] getPhaseEnabled() { return phaseEnabled.clone(); }

    /** Config comes from the GUI using the existing packet shape.
     *  phaseTicks[0] is treated as the swing duration. */
    public void applyConfig(int phaseCount, int[] phaseTicks, boolean[] phaseEnabled) {
        this.phaseCount = Math.max(2, Math.min(6, phaseCount));
        for (int i = 0; i < 6; i++) {
            this.phaseTicks[i]   = Math.max(1, Math.min(200, phaseTicks[i]));
            this.phaseEnabled[i] = phaseEnabled[i];
        }
        this.swingDuration = this.phaseTicks[0];
        ticksInPhase = 0;
        setChanged();
    }

    // ── NBT ───────────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("PhaseCount",  phaseCount);
        tag.putInt("SwingDuration", swingDuration);
        tag.putIntArray("PhaseTicks", phaseTicks);
        byte[] enabled = new byte[6];
        for (int i = 0; i < 6; i++) enabled[i] = phaseEnabled[i] ? (byte) 1 : (byte) 0;
        tag.putByteArray("PhaseEnabled", enabled);
        tag.putInt("ActiveSwing", activeSwingIdx);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("PhaseCount"))    phaseCount   = tag.getInt("PhaseCount");
        if (tag.contains("SwingDuration")) swingDuration = tag.getInt("SwingDuration");
        if (tag.contains("PhaseTicks")) {
            int[] loaded = tag.getIntArray("PhaseTicks");
            for (int i = 0; i < Math.min(6, loaded.length); i++) phaseTicks[i] = loaded[i];
            // Legacy: if no SwingDuration tag, derive from phaseTicks[0]
            if (!tag.contains("SwingDuration")) swingDuration = phaseTicks[0];
        }
        if (tag.contains("PhaseEnabled")) {
            byte[] loaded = tag.getByteArray("PhaseEnabled");
            for (int i = 0; i < Math.min(6, loaded.length); i++) phaseEnabled[i] = loaded[i] != 0;
        }
        if (tag.contains("ActiveSwing")) activeSwingIdx = tag.getInt("ActiveSwing");
        swingDuration = Math.max(2, Math.min(200, swingDuration));
    }
}
