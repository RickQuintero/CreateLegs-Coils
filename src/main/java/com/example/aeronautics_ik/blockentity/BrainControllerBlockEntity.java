package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.ik.TwoBoneIK;
import com.example.aeronautics_ik.item.ProbeMoverItem;
import com.example.aeronautics_ik.network.BrainVisualPacket;
import com.example.aeronautics_ik.network.LinkUpdatePacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * IK brain with procedural stepping, fully sub-level-aware.
 *
 * ── IK coordinate space fix ──────────────────────────────────────────────────
 * Previous versions called TwoBoneIK.solve(hipWorld, footWorld, L1, L2) with
 * world-space positions and sent the resulting angles directly to the bearing's
 * ANGULAR_X motor — which operates in the bearing's LOCAL (sub-level) frame.
 * When the ship tilted, world-space angles diverged from local-space angles,
 * making legs collapse or hyperextend.
 *
 * Fix: the IK is now solved entirely in sub-level LOCAL space:
 *   1. hipLocal = plot-space BlockPos of bearing[0] (already local)
 *   2. footTargetLocal = inverse-rotate (footTargetWorld − hipWorld) by the
 *      sub-level's orientation, then add hipLocal.
 *   3. TwoBoneIK.solve(hipLocal, footTargetLocal, L1, L2) → angles that are
 *      directly valid as ANGULAR_X motor targets.
 * The bearing drives are unchanged; only the inputs to TwoBoneIK change.
 *
 * Assembly angles stored in LegChainConfig are also now computed in local
 * (plot) space — see addLinkedBearing(). Existing NBT remains loadable;
 * angles are corrected on the next re-link.
 *
 * ── Gait controller integration ──────────────────────────────────────────────
 * When a {@link GaitClockBlockEntity} scans and finds this brain it calls
 * {@link #setGaitPhase(boolean)} each tick:
 *   PLANTED (false): hold current leg position, do not step.
 *   SWING   (true):  initiate or continue a step toward the velocity-forward
 *                    target (see computeStrideTarget).
 *
 * When not gait-controlled the brain falls back to its standalone AUTO mode:
 * redstone analog 0–15 controls speed; step trigger is distance from planted
 * to ideal; adjacent legs cannot step simultaneously.
 *
 * ── Velocity-forward step planner ────────────────────────────────────────────
 * When a swing is initiated under gait control, the step target is computed by:
 *   1. Reading the sub-level's current linear velocity.
 *   2. Projecting the current planted foot forward along the horizontal velocity
 *      direction by strideLength blocks.
 *   3. Raycasting downward from that projected point to find the ground.
 *   4. If no ground is found within raycastMaxDist, keep the current foot —
 *      never step into air.
 * When the machine is stationary the planner falls back to the original
 * footOffset-based raycast.
 */
public class BrainControllerBlockEntity extends BlockEntity {

    // ── Reflection cache (SwivelBearingBlockEntity – no compile dep) ─────────
    private static volatile Field   F_TARGET_ANGLE;
    private static volatile Field   F_HANDLE;
    private static volatile Method  M_IS_ASSEMBLED;
    private static volatile boolean reflectionReady = false;

    private static boolean ensureReflection(BlockEntity be) {
        if (reflectionReady) return true;
        try {
            Class<?> cls = be.getClass();
            F_TARGET_ANGLE = cls.getDeclaredField("targetAngleDegrees");
            F_TARGET_ANGLE.setAccessible(true);
            F_HANDLE = cls.getDeclaredField("handle");
            F_HANDLE.setAccessible(true);
            M_IS_ASSEMBLED = cls.getMethod("isAssembled");
            reflectionReady = true;
            return true;
        } catch (Exception e) {
            AeronauticsIK.LOGGER.error("SwivelBearingBlockEntity reflection failed: {}", e.getMessage());
            return false;
        }
    }

    // ── Persisted config ──────────────────────────────────────────────────────
    private final List<LegChainConfig> legChains = new ArrayList<>();
    private float raycastMaxDist = 15.0f;
    private boolean visualize    = false;

    /**
     * Base speed (1–15).  Used when not gait-controlled and in AUTO mode with
     * no redstone signal present.  A connected redstone signal overrides this
     * value when power > 0.
     */
    private int globalSpeed = 8;

    // ── Step mode (standalone / not gait-controlled) ──────────────────────────
    public enum StepMode { AUTO, REDSTONE_STEP }
    private StepMode stepMode = StepMode.AUTO;

    // ── Gait-controller integration ───────────────────────────────────────────
    /**
     * True when a GaitClockBlockEntity is actively commanding this brain.
     * Set to true by the first setGaitPhase() call each tick; reset to false
     * after 2 ticks of silence so standalone mode resumes automatically.
     */
    private volatile boolean gaitControlled = false;
    /** Phase commanded by the GaitClock: true = SWING, false = PLANTED. */
    private volatile boolean gaitIsSwing    = false;
    /** Counts down from 2; reset to 2 on each setGaitPhase() call. */
    private int gaitSilenceTicks = 0;

    // ── Runtime state (not saved) ─────────────────────────────────────────────
    private final List<LegState> legStates = new ArrayList<>();
    private boolean prevRedstoneActive     = false;
    private Vec3    probeOverride          = null;

    public BrainControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRAIN_CONTROLLER.get(), pos, state);
    }

    // ── Gait controller API ───────────────────────────────────────────────────

    /**
     * Called by {@link GaitClockBlockEntity} each tick.
     * Marks this brain as gait-controlled and sets the current swing phase.
     */
    public void setGaitPhase(boolean isSwing) {
        this.gaitControlled  = true;
        this.gaitIsSwing     = isSwing;
        this.gaitSilenceTicks = 2;
        if (!isSwing) {
            // Immediately stop any in-progress step when commanded to plant
            for (LegState ls : legStates) {
                if (ls.isStepping) {
                    ls.isStepping = false;
                    ls.plantedPos = ls.stepTo; // commit wherever the foot is heading
                }
            }
        }
    }

    /**
     * Returns true when all legs of this brain are currently planted (not stepping).
     * Used by {@link GaitClockBlockEntity} for body-mass awareness.
     */
    public boolean isLegPlanted() {
        if (legStates.isEmpty()) return true;
        for (LegState ls : legStates) {
            if (ls.isStepping) return false;
        }
        return true;
    }

    // ── Tick ──────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  BrainControllerBlockEntity be) {
        if (be.legChains.isEmpty()) return;
        ServerLevel sl = (ServerLevel) level;

        while (be.legStates.size() < be.legChains.size()) be.legStates.add(new LegState());
        while (be.legStates.size() > be.legChains.size())
            be.legStates.remove(be.legStates.size() - 1);

        // Visualization — only when explicitly enabled via the Brain Config GUI.
        // Holding a Probe Mover no longer auto-enables; toggle Visualize in the GUI.
        if (be.visualize) {
            for (ServerPlayer sp : sl.players()) {
                be.sendVisualizationTo(sp, sl);
            }
        }

        // Tick down gait silence counter
        if (be.gaitSilenceTicks > 0) {
            be.gaitSilenceTicks--;
        } else {
            be.gaitControlled = false; // GaitClock stopped calling → standalone mode
        }

        // ── GAIT-CONTROLLED PATH ──────────────────────────────────────────────
        if (be.gaitControlled) {
            int power = be.globalSpeed > 0 ? be.globalSpeed : 8;
            for (int i = 0; i < be.legChains.size(); i++) {
                be.tickLegGait(sl, i, power);
            }
            return;
        }

        // ── STANDALONE PATH (original logic) ─────────────────────────────────
        int redstone = level.getBestNeighborSignal(pos);

        if (be.stepMode == StepMode.REDSTONE_STEP) {
            boolean active = redstone > 0;
            for (int i = 0; i < be.legChains.size(); i++) be.updateLegRaycast(sl, i);
            boolean justActivated = active && !be.prevRedstoneActive;
            be.prevRedstoneActive = active;
            if (!active) return;
            int power = be.globalSpeed > 0 ? be.globalSpeed : 8;
            if (justActivated) for (LegState ls : be.legStates) ls.pendingImmediateStep = true;
            for (int i = 0; i < be.legChains.size(); i++) be.tickLegStandalone(sl, i, power);
            return;
        }

        int power = redstone > 0 ? redstone : be.globalSpeed;
        if (power == 0) return;

        boolean shouldBeActive = !be.legChains.isEmpty();
        if (state.getValue(com.example.aeronautics_ik.block.BrainControllerBlock.ACTIVE) != shouldBeActive)
            level.setBlock(pos, state.setValue(com.example.aeronautics_ik.block.BrainControllerBlock.ACTIVE, shouldBeActive), 3);

        for (int i = 0; i < be.legChains.size(); i++) be.tickLegStandalone(sl, i, power);
    }

    // ── Gait-controlled leg tick ──────────────────────────────────────────────

    private void tickLegGait(ServerLevel level, int legIndex, int power) {
        LegChainConfig chain  = legChains.get(legIndex);
        LegState       lstate = legStates.get(legIndex);
        if (chain.bearingPositions.isEmpty()) return;

        Vec3 hipWorld = getWorldPhysicsPos(level, chain.bearingPositions.get(0));

        // Bone lengths
        float L1 = chain.boneLengths.size() > 1 ? chain.boneLengths.get(1)
                 : chain.boneLengths.size() > 0  ? chain.boneLengths.get(0) : 1.0f;
        float L2 = chain.boneLengths.size() > 2 ? chain.boneLengths.get(2) : L1;

        // Probe override: directly track probe position, skip gait logic
        if (probeOverride != null) {
            float[] ar = solveIK(level, chain, hipWorld, probeOverride, L1, L2);
            driveBearings(level, chain, lstate, ar, power, false);
            return;
        }

        // Initialise planted position if not set
        if (lstate.plantedPos == null) {
            Vec3 rotOff  = rotateOffsetBySubLevel(level, chain.bearingPositions.get(0), chain.footOffset);
            Vec3 probe   = hipWorld.add(rotOff);
            lstate.plantedPos = raycastDown(level, probe);
        }

        int dynTicks = Math.max(2, 40 / power);

        if (gaitIsSwing) {
            // SWING phase: start stepping if not already doing so
            if (!lstate.isStepping) {
                Vec3 target = computeStrideTarget(level, chain, lstate);
                lstate.stepFrom         = lstate.plantedPos;
                lstate.stepTo           = target;
                lstate.isStepping       = true;
                lstate.stepTick         = 0;
                lstate.dynamicStepTicks = dynTicks;
            }
        }
        // (PLANTED phase: isStepping was already cleared by setGaitPhase(false))

        // Arc computation (shared by both phases)
        Vec3 ikTarget;
        if (lstate.isStepping) {
            lstate.stepTick++;
            float t      = Math.min(1.0f, (float) lstate.stepTick / lstate.dynamicStepTicks);
            float smooth = t * t * (3f - 2f * t);
            Vec3  flat   = lerp(lstate.stepFrom, lstate.stepTo, smooth);
            double arc   = chain.stepHeight * Math.sin(t * Math.PI);
            ikTarget = flat.add(0, arc, 0);
            if (lstate.stepTick >= lstate.dynamicStepTicks) {
                lstate.isStepping = false;
                lstate.plantedPos = lstate.stepTo;
            }
        } else {
            ikTarget = lstate.plantedPos;
        }

        float[] anglesRad = solveIK(level, chain, hipWorld, ikTarget, L1, L2);
        driveBearings(level, chain, lstate, anglesRad, power, false);
    }

    // ── Standalone leg tick (original behaviour, preserved exactly) ───────────

    private int debugTick = 0;

    private void tickLegStandalone(ServerLevel level, int legIndex, int power) {
        LegChainConfig chain  = legChains.get(legIndex);
        LegState       lstate = legStates.get(legIndex);
        if (chain.bearingPositions.isEmpty()) return;

        Vec3 hipWorld = getWorldPhysicsPos(level, chain.bearingPositions.get(0));

        boolean shouldLog = (legIndex == 0 && debugTick++ % 20 == 0);
        if (shouldLog) {
            AeronauticsIK.LOGGER.info("=== IK DEBUG LEG {} ===", legIndex);
            for (int dbg = 0; dbg < chain.bearingPositions.size(); dbg++) {
                BlockPos bp = chain.bearingPositions.get(dbg);
                Vec3 wp = getWorldPhysicsPos(level, bp);
                BlockEntity dbe = level.getBlockEntity(bp);
                String beType  = dbe == null ? "NULL" : dbe.getClass().getSimpleName();
                boolean isAssembled = false;
                if (dbe != null && M_IS_ASSEMBLED != null) {
                    try { isAssembled = (boolean) M_IS_ASSEMBLED.invoke(dbe); } catch(Exception ignored){}
                }
                AeronauticsIK.LOGGER.info("  Bearing[{}] plotPos=({},{},{}) worldPhys=({},{},{}) type={} assembled={}",
                        dbg, bp.getX(), bp.getY(), bp.getZ(),
                        String.format("%.2f", wp.x), String.format("%.2f", wp.y), String.format("%.2f", wp.z),
                        beType, isAssembled);
            }
        }

        float L1 = chain.boneLengths.size() > 1 ? chain.boneLengths.get(1)
                 : chain.boneLengths.size() > 0  ? chain.boneLengths.get(0) : 1.0f;
        float L2 = chain.boneLengths.size() > 2 ? chain.boneLengths.get(2) : L1;

        if (probeOverride != null) {
            float[] ar = solveIK(level, chain, hipWorld, probeOverride, L1, L2);
            if (shouldLog) AeronauticsIK.LOGGER.info("  PROBE MODE → hip={}° knee={}°",
                    String.format("%.1f", Math.toDegrees(ar[0])),
                    String.format("%.1f", Math.toDegrees(ar[1])));
            driveBearings(level, chain, lstate, ar, power, shouldLog);
            return;
        }

        Vec3 rotatedOffset = chain.bearingPositions.isEmpty() ? chain.footOffset
                : rotateOffsetBySubLevel(level, chain.bearingPositions.get(0), chain.footOffset);
        Vec3 probePos = hipWorld.add(rotatedOffset);
        Vec3 idealPos = raycastDown(level, probePos);

        lstate.lastIdealPos = idealPos;
        if (lstate.plantedPos == null) lstate.plantedPos = idealPos;

        int dynTicks = Math.max(2, 40 / power);

        if (lstate.pendingImmediateStep) {
            lstate.pendingImmediateStep = false;
            if (!lstate.isStepping) {
                lstate.stepFrom         = lstate.plantedPos;
                lstate.stepTo           = idealPos;
                lstate.isStepping       = true;
                lstate.stepTick         = 0;
                lstate.dynamicStepTicks = dynTicks;
            }
        }

        boolean blocked = legChains.size() > 1 && adjacentLegStepping(legIndex);
        if (!lstate.isStepping) {
            double dist = lstate.plantedPos.distanceTo(idealPos);
            if (dist > chain.stepRange && !blocked) {
                lstate.stepFrom         = lstate.plantedPos;
                lstate.stepTo           = idealPos;
                lstate.isStepping       = true;
                lstate.stepTick         = 0;
                lstate.dynamicStepTicks = dynTicks;
                if (shouldLog) AeronauticsIK.LOGGER.info("  STEP triggered dist={}", String.format("%.2f", dist));
            }
        }

        Vec3 ikTarget;
        if (lstate.isStepping) {
            lstate.stepTick++;
            float t      = Math.min(1.0f, (float) lstate.stepTick / lstate.dynamicStepTicks);
            float smooth = t * t * (3f - 2f * t);
            Vec3  flat   = lerp(lstate.stepFrom, lstate.stepTo, smooth);
            double arc   = chain.stepHeight * Math.sin(t * Math.PI);
            ikTarget = flat.add(0, arc, 0);
            if (lstate.stepTick >= lstate.dynamicStepTicks) {
                lstate.isStepping = false;
                lstate.plantedPos = lstate.stepTo;
            }
        } else {
            ikTarget = lstate.plantedPos;
        }

        float[] anglesRad = solveIK(level, chain, hipWorld, ikTarget, L1, L2);

        if (shouldLog) AeronauticsIK.LOGGER.info("  IK→ hip={}° knee={}°",
                String.format("%.1f", Math.toDegrees(anglesRad[0])),
                String.format("%.1f", Math.toDegrees(anglesRad[1])));

        driveBearings(level, chain, lstate, anglesRad, power, shouldLog);
    }

    // ── LOCAL-SPACE IK SOLVE ──────────────────────────────────────────────────

    /**
     * Solves two-bone IK in the sub-level's LOCAL coordinate space.
     *
     * The bearing's ANGULAR_X motor targets angles relative to its own (local)
     * frame. Sending world-space angles is correct only when the ship is
     * perfectly level; it breaks the moment the sub-level rotates.
     *
     * Conversion: the foot target (a world-space position) is inverse-rotated
     * into local space relative to the hip.  The hip is expressed in plot-space
     * (its BlockPos inside the sub-level), which IS the local frame.
     *
     * If bearing[0] is not in a sub-level (regular world) local space == world
     * space and no transformation is needed.
     */
    private float[] solveIK(ServerLevel level, LegChainConfig chain,
                             Vec3 hipWorld, Vec3 footTargetWorld,
                             float L1, float L2) {
        if (chain.bearingPositions.isEmpty())
            return new float[]{0f, 0f};

        BlockPos b0 = chain.bearingPositions.get(0);
        ServerSubLevel sl = getSubLevelForBearing(level, b0);

        if (sl == null) {
            // Not in a sub-level: world space = local space, solve directly
            return TwoBoneIK.solve(hipWorld, footTargetWorld, L1, L2);
        }

        // Hip in local (plot) space — the BlockPos IS the local-frame coordinate
        Vec3 hipLocal = new Vec3(b0.getX() + 0.5, b0.getY() + 0.5, b0.getZ() + 0.5);

        // Foot target: inverse-rotate the relative vector from world to local
        Vec3 footLocal = worldToLocal(sl, hipWorld, hipLocal, footTargetWorld);

        return TwoBoneIK.solve(hipLocal, footLocal, L1, L2,
                chain.bearingPositions.size() > 0 && isMirrorKnee(chain));
    }

    /**
     * Converts a world-space position to local (sub-level plot) space,
     * expressed relative to the hip's local position.
     *
     * Since logicalPose().transformPosition() = rotate(local, orientation) + T,
     * the inverse is: local_relative = inverseRotate(world_relative, orientation)
     *
     * We only need the rotation inverse — translation cancels out because we
     * work with relative vectors (footWorld − hipWorld).
     */
    private static Vec3 worldToLocal(ServerSubLevel sl, Vec3 hipWorld,
                                      Vec3 hipLocal, Vec3 worldPos) {
        Vector3d rel = new Vector3d(
                worldPos.x - hipWorld.x,
                worldPos.y - hipWorld.y,
                worldPos.z - hipWorld.z);
        sl.logicalPose().orientation().transformInverse(rel);
        return new Vec3(hipLocal.x + rel.x, hipLocal.y + rel.y, hipLocal.z + rel.z);
    }

    /** Finds the ServerSubLevel that contains the given bearing BlockPos. */
    private ServerSubLevel getSubLevelForBearing(ServerLevel level, BlockPos pos) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(pos)) return null;
        int bChunkX       = pos.getX() >> 4;
        int bChunkZ       = pos.getZ() >> 4;
        int logPlotSize   = container.getLogPlotSize();
        int plotSizeChunks = 1 << logPlotSize;
        for (ServerSubLevel sl : container.getAllSubLevels()) {
            LevelPlot plot = sl.getPlot();
            int plotChunkX = plot.plotPos.x << logPlotSize;
            int plotChunkZ = plot.plotPos.z << logPlotSize;
            if (bChunkX >= plotChunkX && bChunkX < plotChunkX + plotSizeChunks
             && bChunkZ >= plotChunkZ && bChunkZ < plotChunkZ + plotSizeChunks)
                return sl;
        }
        return null;
    }

    private static boolean isMirrorKnee(LegChainConfig chain) {
        return false; // override via config if needed in future
    }

    // ── VELOCITY-FORWARD STEP PLANNER ─────────────────────────────────────────

    /**
     * Computes the target foot position for the next step.
     *
     * When the sub-level has horizontal velocity the foot is projected forward
     * along the velocity direction by {@code chain.strideLength} blocks, then
     * a downward raycast finds the ground at that projected point.
     *
     * If the projection finds no ground (e.g. stepping over a gap) the brain
     * keeps the current planted position — it never steps into air.
     *
     * Falls back to the original footOffset-based raycast when the sub-level is
     * stationary or the bearing is not in a sub-level.
     */
    private Vec3 computeStrideTarget(ServerLevel level, LegChainConfig chain,
                                      LegState lstate) {
        if (chain.bearingPositions.isEmpty()) return lstate.plantedPos;

        ServerSubLevel sl = getSubLevelForBearing(level, chain.bearingPositions.get(0));

        Vec3 currentFoot = lstate.plantedPos != null
                ? lstate.plantedPos
                : getWorldPhysicsPos(level, chain.bearingPositions.get(0));

        if (sl != null) {
            Vector3d vel = sl.latestLinearVelocity;
            double horizSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
            if (horizSpeed > 0.1) {
                double vx = vel.x / horizSpeed;
                double vz = vel.z / horizSpeed;
                double stride = chain.strideLength;

                // Project current foot forward along velocity
                Vec3 projPoint = new Vec3(
                        currentFoot.x + vx * stride,
                        currentFoot.y + 2.0,   // lift to raycast from above
                        currentFoot.z + vz * stride);

                Vec3 hit  = raycastDown(level, projPoint);
                Vec3 miss = projPoint.add(0, -(2.0 + raycastMaxDist), 0);

                // If ground was found (y is notably above the miss floor) use it
                if (hit.y > miss.y + 0.05) return hit;

                // No ground found ahead — hold current planted position (don't step into air)
                return lstate.plantedPos != null ? lstate.plantedPos : currentFoot;
            }
        }

        // Stationary or not in sub-level: fall back to footOffset-based raycast
        Vec3 hipWorld  = getWorldPhysicsPos(level, chain.bearingPositions.get(0));
        Vec3 rotOff    = rotateOffsetBySubLevel(level, chain.bearingPositions.get(0),
                                                chain.footOffset);
        Vec3 probePos  = hipWorld.add(rotOff);
        return raycastDown(level, probePos);
    }

    // ── Bearing drive (unchanged from original) ────────────────────────────────

    private void driveBearings(ServerLevel level, LegChainConfig chain,
                                LegState lstate, float[] anglesRad,
                                int power, boolean shouldLog) {
        double lerpFactor = 0.03 + (power / 15.0) * 0.22;

        if (lstate.smoothAngles == null
                || lstate.smoothAngles.length < chain.bearingPositions.size()) {
            lstate.smoothAngles = new double[chain.bearingPositions.size()];
        }

        for (int j = 0; j < chain.bearingPositions.size() && j < anglesRad.length; j++) {
            BlockEntity be = level.getBlockEntity(chain.bearingPositions.get(j));
            if (be == null || !be.getClass().getName().endsWith("SwivelBearingBlockEntity")) continue;
            if (!ensureReflection(be)) continue;
            try {
                if (!(boolean) M_IS_ASSEMBLED.invoke(be)) continue;

                double assemblyDeg = (j == 0 && j + 1 < chain.assemblyAngles.size())
                        ? chain.assemblyAngles.get(j + 1) : 0.0;
                double motorSign = chain.motorFlip ? -1.0 : 1.0;
                double rawDeg = (Math.toDegrees(anglesRad[j]) - assemblyDeg) * motorSign;
                rawDeg = Math.max(chain.minAngle, Math.min(chain.maxAngle, rawDeg));

                double smoothed = lstate.smoothAngles[j]
                        + (rawDeg - lstate.smoothAngles[j]) * lerpFactor;
                lstate.smoothAngles[j] = smoothed;

                F_TARGET_ANGLE.setDouble(be, smoothed);

                // The bearing's field is a RotaryConstraintHandle, but that interface moved
                // packages in Sable 2.0 (constraint.rotary -> constraint). Its parent
                // PhysicsConstraintHandle declares setMotor/isValid and exists unchanged in
                // both Sable 1.2.x and 2.x, so only reference the parent here.
                Object rawHandle = F_HANDLE.get(be);
                if (rawHandle instanceof PhysicsConstraintHandle handle && handle.isValid()) {
                    double stiffness;
                    boolean hasMaxForce;
                    double  maxForce;
                    if (lstate.isStepping) {
                        float t = Math.min(1.0f,
                                (float) lstate.stepTick / Math.max(1, lstate.dynamicStepTicks));
                        if (t >= 0.8f) {
                            double land = (t - 0.8) / 0.2;
                            stiffness = Math.max(40.0, 2000.0 * (1.0 - land));
                        } else {
                            stiffness = 2000.0;
                        }
                        hasMaxForce = false;
                        maxForce    = 0.0;
                    } else {
                        stiffness   = 800.0;
                        hasMaxForce = true;
                        maxForce    = 400.0;
                    }
                    handle.setMotor(ConstraintJointAxis.ANGULAR_X,
                            Math.toRadians(smoothed),
                            stiffness, 50.0,
                            hasMaxForce, maxForce);
                }

                if (shouldLog)
                    AeronauticsIK.LOGGER.info("  ->bearing[{}] assembly={}° raw={}° smooth={}°",
                            j, String.format("%.1f", assemblyDeg),
                            String.format("%.1f", rawDeg), String.format("%.1f", smoothed));
            } catch (LinkageError e) {
                // A Sable / Create Aeronautics update removed or moved an API used above.
                // Don't take the server down: log once and leave the bearings alone.
                if (!sableApiWarned) {
                    sableApiWarned = true;
                    AeronauticsIK.LOGGER.error("Swivel bearing drive disabled: the installed Sable / "
                            + "Create Aeronautics version is not compatible with this version of "
                            + "Legs & Coils ({}). Please report it with your Sable version.", e.toString());
                }
            } catch (Exception e) {
                AeronauticsIK.LOGGER.warn("driveBearings[{}] failed: {}", j, e.getMessage());
            }
        }
    }

    private static volatile boolean sableApiWarned = false;

    // ── Sub-level-aware world-position resolver (unchanged) ───────────────────

    private Vec3 getWorldPhysicsPos(ServerLevel level, BlockPos pos) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(pos)) {
            return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        }
        int bChunkX = pos.getX() >> 4;
        int bChunkZ = pos.getZ() >> 4;
        int logPlotSize    = container.getLogPlotSize();
        int plotSizeChunks = 1 << logPlotSize;
        for (ServerSubLevel sl : container.getAllSubLevels()) {
            LevelPlot plot = sl.getPlot();
            int plotChunkX = plot.plotPos.x << logPlotSize;
            int plotChunkZ = plot.plotPos.z << logPlotSize;
            if (bChunkX >= plotChunkX && bChunkX < plotChunkX + plotSizeChunks
             && bChunkZ >= plotChunkZ && bChunkZ < plotChunkZ + plotSizeChunks) {
                Vector3d v = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                sl.logicalPose().transformPosition(v);
                return new Vec3(v.x, v.y, v.z);
            }
        }
        return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    private Vec3 rotateOffsetBySubLevel(ServerLevel level, BlockPos bearing0, Vec3 offset) {
        if (offset.lengthSqr() < 1e-12) return offset;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(bearing0)) return offset;
        int bChunkX = bearing0.getX() >> 4;
        int bChunkZ = bearing0.getZ() >> 4;
        int logPlotSize    = container.getLogPlotSize();
        int plotSizeChunks = 1 << logPlotSize;
        for (ServerSubLevel sl : container.getAllSubLevels()) {
            LevelPlot plot = sl.getPlot();
            int plotChunkX = plot.plotPos.x << logPlotSize;
            int plotChunkZ = plot.plotPos.z << logPlotSize;
            if (bChunkX >= plotChunkX && bChunkX < plotChunkX + plotSizeChunks
             && bChunkZ >= plotChunkZ && bChunkZ < plotChunkZ + plotSizeChunks) {
                Vector3d v = new Vector3d(offset.x, offset.y, offset.z);
                sl.logicalPose().orientation().transform(v);
                return new Vec3(v.x, v.y, v.z);
            }
        }
        return offset;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void updateLegRaycast(ServerLevel level, int legIndex) {
        if (legIndex >= legChains.size() || legIndex >= legStates.size()) return;
        LegChainConfig chain  = legChains.get(legIndex);
        LegState       lstate = legStates.get(legIndex);
        if (chain.bearingPositions.isEmpty()) return;
        Vec3 hipWorld = getWorldPhysicsPos(level, chain.bearingPositions.get(0));
        Vec3 rotatedOffset = rotateOffsetBySubLevel(
                level, chain.bearingPositions.get(0), chain.footOffset);
        Vec3 probePos = hipWorld.add(rotatedOffset);
        lstate.lastIdealPos = raycastDown(level, probePos);
        if (lstate.plantedPos == null) lstate.plantedPos = lstate.lastIdealPos;
    }

    private boolean adjacentLegStepping(int i) {
        int n = legStates.size();
        if (n < 2) return false;
        return legStates.get((i - 1 + n) % n).isStepping
            || legStates.get((i + 1)     % n).isStepping;
    }

    private Vec3 raycastDown(ServerLevel level, Vec3 probe) {
        Vec3 start = probe.add(0, 2, 0);
        Vec3 end   = probe.add(0, -raycastMaxDist, 0);
        HitResult hit = level.clip(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() != HitResult.Type.MISS ? hit.getLocation() : end;
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, float t) {
        return new Vec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
    }

    // ── Config + link management ──────────────────────────────────────────────

    public void setProbeOverride(Vec3 pos) {
        this.probeOverride = pos;
        if (pos == null) legStates.forEach(s -> s.plantedPos = null);
    }

    public void sendVisualizationTo(ServerPlayer player, ServerLevel level) {
        if (legChains.isEmpty() || legStates.isEmpty()) return;
        LegChainConfig chain = legChains.get(0);
        LegState       state = legStates.get(0);
        if (chain.bearingPositions.isEmpty()) return;

        Vec3 hipWorld = getWorldPhysicsPos(level, chain.bearingPositions.get(0));
        float L1 = chain.boneLengths.size() > 1 ? chain.boneLengths.get(1)
                 : chain.boneLengths.size() > 0  ? chain.boneLengths.get(0) : 1.0f;
        float L2 = chain.boneLengths.size() > 2 ? chain.boneLengths.get(2) : L1;

        Vec3 probePos;
        if (probeOverride != null) {
            probePos = probeOverride;
        } else {
            Vec3 rotOff = chain.bearingPositions.isEmpty() ? chain.footOffset
                    : rotateOffsetBySubLevel(level, chain.bearingPositions.get(0), chain.footOffset);
            probePos = hipWorld.add(rotOff);
        }
        Vec3 idealPos   = raycastDown(level, probePos);
        Vec3 plantedPos = state.plantedPos != null ? state.plantedPos : idealPos;
        Vec3 ikTarget   = state.isStepping
                ? lerp(state.stepFrom, state.stepTo,
                        Math.min(1f, (float) state.stepTick / Math.max(1, state.dynamicStepTicks)))
                : plantedPos;

        float[] vizAngles = TwoBoneIK.solve(hipWorld, ikTarget, L1, L2);
        Vec3 hip2target = ikTarget.subtract(hipWorld);
        double hDist = Math.sqrt(hip2target.x * hip2target.x + hip2target.z * hip2target.z);
        Vec3 hUnit = hDist > 0.001 ? new Vec3(hip2target.x / hDist, 0, hip2target.z / hDist)
                                   : new Vec3(1, 0, 0);
        Vec3 kneeIK = new Vec3(
                hipWorld.x + L1 * Math.cos(vizAngles[0]) * hUnit.x,
                hipWorld.y + L1 * Math.sin(vizAngles[0]),
                hipWorld.z + L1 * Math.cos(vizAngles[0]) * hUnit.z);

        List<Vec3> bearingWorldPos = new ArrayList<>();
        for (BlockPos bp : chain.bearingPositions)
            bearingWorldPos.add(getWorldPhysicsPos(level, bp));

        PacketDistributor.sendToPlayer(player,
                new BrainVisualPacket(worldPosition, probePos, idealPos,
                        plantedPos, ikTarget, state.isStepping, bearingWorldPos, kneeIK));
    }

    public void applyConfigUpdate(double stepRange, double stepHeight,
                                   Vec3 footOffset, int speed) {
        for (LegChainConfig chain : legChains) {
            chain.stepRange  = stepRange;
            chain.stepHeight = stepHeight;
            chain.footOffset = footOffset;
        }
        this.globalSpeed = Math.max(0, Math.min(15, speed));
        legStates.forEach(s -> s.plantedPos = null);
        setChanged();
    }

    public LegChainConfig getFirstChainConfig() {
        return legChains.isEmpty() ? null : legChains.get(0);
    }
    public int getGlobalSpeed() { return globalSpeed; }

    // ── Link management ───────────────────────────────────────────────────────

    public void addLinkedBearing(BlockPos pos) {
        if (!(level instanceof ServerLevel sl)) return;
        if (legChains.isEmpty()) legChains.add(new LegChainConfig());
        LegChainConfig chain = legChains.get(legChains.size() - 1);
        if (chain.bearingPositions.contains(pos)) return;

        BlockPos prevBP = chain.bearingPositions.isEmpty() ? worldPosition
                : chain.bearingPositions.get(chain.bearingPositions.size() - 1);

        // ── Bone length: use world physics positions (correct distance in any space) ──
        Vec3 prevWorld = getWorldPhysicsPos(sl, prevBP);
        Vec3 thisWorld = getWorldPhysicsPos(sl, pos);
        float boneLen  = (float) prevWorld.distanceTo(thisWorld);

        // ── Assembly angle: use LOCAL (plot) space — stable regardless of ship tilt ──
        // Plot-space BlockPos positions ARE the local-frame coordinates.
        // The angle in local space is what the bearing's ANGULAR_X motor expects.
        Vec3 prevLocal = new Vec3(prevBP.getX() + 0.5, prevBP.getY() + 0.5, prevBP.getZ() + 0.5);
        Vec3 thisLocal = new Vec3(pos.getX() + 0.5,    pos.getY() + 0.5,    pos.getZ() + 0.5);
        Vec3 deltaLocal = thisLocal.subtract(prevLocal);
        double horizLocal = Math.sqrt(deltaLocal.x * deltaLocal.x + deltaLocal.z * deltaLocal.z);
        double assemblyPitchDeg = Math.toDegrees(Math.atan2(deltaLocal.y, horizLocal));

        chain.boneLengths.add(boneLen);
        chain.assemblyAngles.add(assemblyPitchDeg);
        chain.bearingPositions.add(pos);

        while (legStates.size() < legChains.size()) legStates.add(new LegState());
        legStates.get(legChains.size() - 1).plantedPos = null;

        AeronauticsIK.LOGGER.info("Linked bearing at {} | localDelta={} | boneLen={} | assemblyAngle(local)={}°",
                pos, deltaLocal, boneLen, assemblyPitchDeg);
        setChanged();
        broadcastLinks();
    }

    public void removeLinkedBearing(BlockPos pos) {
        for (int i = 0; i < legChains.size(); i++) {
            LegChainConfig chain = legChains.get(i);
            int idx = chain.bearingPositions.indexOf(pos);
            if (idx >= 0) {
                chain.bearingPositions.remove(idx);
                if (idx < chain.boneLengths.size())    chain.boneLengths.remove(idx);
                if (idx < chain.assemblyAngles.size()) chain.assemblyAngles.remove(idx);
                if (i  < legStates.size())             legStates.get(i).plantedPos = null;
            }
        }
        legChains.removeIf(c -> c.bearingPositions.isEmpty());
        setChanged();
        broadcastLinks();
    }

    public boolean isLinked(BlockPos pos) {
        return legChains.stream().anyMatch(c -> c.bearingPositions.contains(pos));
    }

    private void broadcastLinks() {
        if (level instanceof ServerLevel sl) {
            List<BlockPos> flat = new ArrayList<>();
            legChains.forEach(c -> flat.addAll(c.bearingPositions));
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(worldPosition),
                    new LinkUpdatePacket(worldPosition, flat));
        }
    }

    // ── NBT ───────────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("RaycastDist", raycastMaxDist);
        tag.putInt("GlobalSpeed",   globalSpeed);
        tag.putBoolean("Visualize", visualize);
        tag.putString("StepMode",   stepMode.name());
        ListTag list = new ListTag();
        for (LegChainConfig c : legChains) list.add(c.save());
        tag.put("LegChains", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("RaycastDist")) raycastMaxDist = tag.getFloat("RaycastDist");
        if (tag.contains("GlobalSpeed")) globalSpeed   = tag.getInt("GlobalSpeed");
        if (tag.contains("Visualize"))   visualize     = tag.getBoolean("Visualize");
        if (tag.contains("StepMode")) {
            try { stepMode = StepMode.valueOf(tag.getString("StepMode")); }
            catch (Exception ignored) { stepMode = StepMode.AUTO; }
        }
        legChains.clear(); legStates.clear();
        tag.getList("LegChains", Tag.TAG_COMPOUND).forEach(t -> {
            legChains.add(LegChainConfig.load((CompoundTag) t));
            legStates.add(new LegState());
        });
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }

    public List<LegChainConfig> getLegChains()  { return legChains; }
    public float getRaycastMaxDist()            { return raycastMaxDist; }
    public boolean isVisualize()               { return visualize; }
    public void setVisualize(boolean v)        { this.visualize = v; setChanged(); }
    public StepMode getStepMode()              { return stepMode; }
    public void setStepMode(StepMode m)        { this.stepMode = m; setChanged(); }

    // ── LegState ──────────────────────────────────────────────────────────────

    static class LegState {
        Vec3     plantedPos           = null;
        boolean  isStepping           = false;
        int      stepTick             = 0;
        int      dynamicStepTicks     = 8;
        Vec3     stepFrom             = Vec3.ZERO;
        Vec3     stepTo               = Vec3.ZERO;
        double[] smoothAngles         = null;
        Vec3     lastIdealPos         = null;
        boolean  pendingImmediateStep = false;
    }

    // ── LegChainConfig ────────────────────────────────────────────────────────

    public static class LegChainConfig {
        public Vec3   footOffset        = Vec3.ZERO;
        public double minAngle          = -180.0;
        public double maxAngle          =  180.0;
        public double stepRange         = 2.0;
        public double stepHeight        = 0.8;
        public int    stepDurationTicks = 8;
        public boolean motorFlip        = false;
        /** How far ahead (in blocks) to project the foot during velocity-forward stepping. */
        public double strideLength      = 2.0;

        public final List<BlockPos> bearingPositions = new ArrayList<>();
        public final List<Float>    boneLengths      = new ArrayList<>();
        public final List<Double>   assemblyAngles   = new ArrayList<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putDouble("FootX",       footOffset.x);
            t.putDouble("FootY",       footOffset.y);
            t.putDouble("FootZ",       footOffset.z);
            t.putDouble("MinAngle",    minAngle);
            t.putDouble("MaxAngle",    maxAngle);
            t.putDouble("StepRange",   stepRange);
            t.putDouble("StepHeight",  stepHeight);
            t.putInt   ("StepTicks",   stepDurationTicks);
            t.putBoolean("MotorFlip",  motorFlip);
            t.putDouble("StrideLen",   strideLength);
            ListTag list = new ListTag();
            for (int i = 0; i < bearingPositions.size(); i++) {
                CompoundTag e = new CompoundTag();
                BlockPos p = bearingPositions.get(i);
                e.putInt("X", p.getX()); e.putInt("Y", p.getY()); e.putInt("Z", p.getZ());
                if (i < boneLengths.size())    e.putFloat("BoneLen",      boneLengths.get(i));
                if (i < assemblyAngles.size()) e.putDouble("AssemblyAng", assemblyAngles.get(i));
                list.add(e);
            }
            t.put("Bearings", list);
            return t;
        }

        static LegChainConfig load(CompoundTag t) {
            LegChainConfig c = new LegChainConfig();
            c.footOffset        = new Vec3(t.getDouble("FootX"), t.getDouble("FootY"), t.getDouble("FootZ"));
            c.minAngle          = t.contains("MinAngle")   ? t.getDouble("MinAngle")   : -180.0;
            c.maxAngle          = t.contains("MaxAngle")   ? t.getDouble("MaxAngle")   :  180.0;
            c.stepRange         = t.contains("StepRange")  ? t.getDouble("StepRange")  :  2.0;
            c.stepHeight        = t.contains("StepHeight") ? t.getDouble("StepHeight") :  0.8;
            c.stepDurationTicks = t.contains("StepTicks")  ? t.getInt   ("StepTicks")  :  8;
            c.motorFlip         = t.contains("MotorFlip")  && t.getBoolean("MotorFlip");
            c.strideLength      = t.contains("StrideLen")  ? t.getDouble("StrideLen")  :  2.0;
            ListTag list = t.getList("Bearings", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag e = list.getCompound(i);
                c.bearingPositions.add(new BlockPos(e.getInt("X"), e.getInt("Y"), e.getInt("Z")));
                c.boneLengths.add     (e.contains("BoneLen")     ? e.getFloat ("BoneLen")      : 1.0f);
                c.assemblyAngles.add  (e.contains("AssemblyAng") ? e.getDouble("AssemblyAng")  : 0.0);
            }
            return c;
        }
    }
}
