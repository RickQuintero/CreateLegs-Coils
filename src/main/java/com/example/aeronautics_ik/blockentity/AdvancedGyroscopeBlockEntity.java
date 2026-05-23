package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/**
 * Advanced Gyroscope — two-mode orientation controller for Sable sub-levels.
 *
 * ── Mode 0: GYROSCOPE ────────────────────────────────────────────────────────
 *  Aligns the sub-level to world orientation: ship Up stays world Up, Down
 *  stays Down.  Yaw is intentionally free — the gyro never fights rotation
 *  around the Y axis.  Same velocity-position controller as before;
 *  CORRECTION_RATE × baseStrength × (redstone/15) per step.
 *
 * ── Mode 1: INERTIAL DAMPER ──────────────────────────────────────────────────
 *  When redstone transitions OFF→ON, snapshots the current sub-level
 *  orientation as the locked target.  Every physics tick it applies the same
 *  velocity-position controller to hold THAT exact orientation — not
 *  world-aligned, relative to whatever the ship faced at activation.
 *
 *  This is designed for walking machines: activate while the body is level,
 *  and the damper continuously corrects back to that reference frame
 *  regardless of uneven leg forces.  Turning off redstone releases the lock;
 *  turning it on again takes a fresh snapshot.
 *
 *  Unlike Gyroscope mode, the Inertial Damper corrects all three axes
 *  (X, Y, Z — yaw included) because the locked orientation is arbitrary.
 *
 * ── Stability guarantee ───────────────────────────────────────────────────────
 *  Same mass-scaling and IMPULSE_GAIN < 1 as the original controller.
 *  Cannot oscillate regardless of ship size.
 */
public class AdvancedGyroscopeBlockEntity extends BlockEntity
        implements BlockEntitySubLevelActor {

    /** Fraction of remaining error to correct per physics step at full strength. */
    private static final double CORRECTION_RATE   = 0.60;

    /** Fraction of velocity gap to close per step — stability margin. */
    private static final double IMPULSE_GAIN      = 0.50;

    /** Angular speed (rad/s) above which the rope-coupling safety clamp activates. */
    private static final double SPIN_SAFE_THRESHOLD = 1.5;

    // ── Config (GUI-controlled) ───────────────────────────────────────────────
    /** 0 = Gyroscope, 1 = Inertial Damper */
    private volatile int   gyroMode     = 0;
    /** Base correction strength 0.1–1.0; multiplied by redstone scale on top. */
    private volatile float baseStrength = 1.0f;

    // ── Runtime ───────────────────────────────────────────────────────────────
    private volatile int redstonePower     = 0;
    private          int prevRedstonePower = 0;

    /**
     * Locked orientation for Inertial Damper mode.
     * Snapshotted on OFF→ON redstone edge; null when unlocked.
     * Written in sable$tick (game thread), read in sable$physicsTick (physics thread).
     * Volatile reference + defensive copy on snapshot ensures safe handoff.
     */
    private volatile Quaterniond lockedRotation = null;

    public AdvancedGyroscopeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ADVANCED_GYROSCOPE.get(), pos, state);
    }

    // ── Sable game tick ───────────────────────────────────────────────────────

    @Override
    public void sable$tick(ServerSubLevel subLevel) {
        if (level == null) return;

        prevRedstonePower = redstonePower;
        redstonePower     = level.getBestNeighborSignal(worldPosition);

        if (gyroMode == 1) {
            if (redstonePower > 0 && prevRedstonePower == 0) {
                // Redstone OFF → ON: snapshot current orientation as lock target.
                // Defensive copy — logicalPose().orientation() may be a live reference.
                lockedRotation = new Quaterniond(subLevel.logicalPose().orientation());
            } else if (redstonePower == 0) {
                lockedRotation = null;
            }
        } else {
            lockedRotation = null; // Mode changed to Gyroscope; release any lock
        }
    }

    // ── Sable physics tick ────────────────────────────────────────────────────

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel,
                                   RigidBodyHandle handle, double timeStep) {
        if (!handle.isValid() || redstonePower <= 0) return;

        MassData massData = subLevel.getMassTracker();
        if (massData == null || massData.isInvalid()) return;

        Matrix3dc invI = massData.getInverseInertiaTensor();

        if (gyroMode == 0) {
            applyGyroscopeCorrection(handle, invI, subLevel.logicalPose().orientation(), timeStep);
        } else {
            Quaterniond lock = lockedRotation; // volatile read — safe snapshot reference
            if (lock != null) {
                applyInertialDamperCorrection(handle, invI, subLevel.logicalPose().orientation(),
                        lock, timeStep);
            }
        }
    }

    // ── Gyroscope mode ────────────────────────────────────────────────────────

    private void applyGyroscopeCorrection(RigidBodyHandle handle, Matrix3dc invI,
                                           Quaterniondc orientation, double timeStep) {
        // I_eff from X/Z tilt axes only (yaw is exempt)
        double maxInvI = Math.max(Math.abs(invI.m00()), Math.abs(invI.m22()));
        double I_eff   = maxInvI > 1e-10 ? 1.0 / maxInvI : 1.0e8;

        // Tilt error: angle between ship Up and world Up projected onto X/Z axes
        Vector3d shipUp = new Vector3d(0.0, 1.0, 0.0);
        orientation.transform(shipUp);
        double errorX = -shipUp.z;  // cross(shipUp, worldUp).x = -sz
        double errorZ =  shipUp.x;  // cross(shipUp, worldUp).z =  sx

        Vector3d angVel = new Vector3d();
        handle.getAngularVelocity(angVel);

        double rs            = redstonePower / 15.0;
        double angVelMag     = angVel.length();
        double ropeSafeScale = angVelMag > SPIN_SAFE_THRESHOLD
                ? SPIN_SAFE_THRESHOLD / angVelMag : 1.0;

        double effectiveRate = CORRECTION_RATE * baseStrength * rs * ropeSafeScale;
        double targetOmegaX  = errorX * effectiveRate / timeStep;
        double targetOmegaZ  = errorZ * effectiveRate / timeStep;

        double impX = (targetOmegaX - angVel.x) * I_eff * IMPULSE_GAIN;
        double impZ = (targetOmegaZ - angVel.z) * I_eff * IMPULSE_GAIN;

        // Y = 0: yaw is intentionally free in Gyroscope mode
        Vector3d correction = new Vector3d(impX, 0.0, impZ);
        orientation.transformInverse(correction);
        handle.applyAngularImpulse(correction);
    }

    // ── Inertial Damper mode ──────────────────────────────────────────────────

    private void applyInertialDamperCorrection(RigidBodyHandle handle, Matrix3dc invI,
                                                Quaterniondc orientation,
                                                Quaterniond lock, double timeStep) {
        // Include Y axis in I_eff — damper corrects yaw too
        double maxInvI = Math.max(Math.abs(invI.m00()),
                          Math.max(Math.abs(invI.m11()), Math.abs(invI.m22())));
        double I_eff   = maxInvI > 1e-10 ? 1.0 / maxInvI : 1.0e8;

        // Quaternion error: rotation FROM current orientation TO locked target.
        // Q_err = Q_lock × Q_current^-1  (world space)
        Quaterniond qErr = new Quaterniond(lock)
                .mul(new Quaterniond(orientation).invert());

        // Extract axis-angle from error quaternion → world-space angular error vector.
        // q = (w, x, y, z) = (cos(θ/2), axis × sin(θ/2))
        double sinHalf = Math.sqrt(qErr.x()*qErr.x() + qErr.y()*qErr.y() + qErr.z()*qErr.z());
        double halfAngle = Math.atan2(sinHalf, qErr.w()); // numerically stable
        double ex, ey, ez;
        if (sinHalf > 1e-8) {
            double scale = 2.0 * halfAngle / sinHalf;
            ex = qErr.x() * scale;
            ey = qErr.y() * scale;
            ez = qErr.z() * scale;
        } else {
            ex = ey = ez = 0.0;
        }

        Vector3d angVel = new Vector3d();
        handle.getAngularVelocity(angVel);

        double rs            = redstonePower / 15.0;
        double angVelMag     = angVel.length();
        double ropeSafeScale = angVelMag > SPIN_SAFE_THRESHOLD
                ? SPIN_SAFE_THRESHOLD / angVelMag : 1.0;

        double effectiveRate = CORRECTION_RATE * baseStrength * rs * ropeSafeScale;
        double impX = ((ex * effectiveRate / timeStep) - angVel.x) * I_eff * IMPULSE_GAIN;
        double impY = ((ey * effectiveRate / timeStep) - angVel.y) * I_eff * IMPULSE_GAIN;
        double impZ = ((ez * effectiveRate / timeStep) - angVel.z) * I_eff * IMPULSE_GAIN;

        Vector3d correction = new Vector3d(impX, impY, impZ);
        orientation.transformInverse(correction);
        handle.applyAngularImpulse(correction);
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public int   getGyroMode()     { return gyroMode; }
    public float getBaseStrength() { return baseStrength; }

    public void setConfig(int mode, float strength) {
        this.gyroMode     = (mode == 1) ? 1 : 0;
        this.baseStrength = Math.max(0.1f, Math.min(1.0f, strength));
        if (gyroMode == 0) lockedRotation = null; // release lock if switching away
        setChanged();
    }

    // ── NBT ───────────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt  ("GyroMode",     gyroMode);
        tag.putFloat("BaseStrength", baseStrength);
        Quaterniond lock = lockedRotation;
        if (lock != null) {
            tag.putDouble("LockW", lock.w());
            tag.putDouble("LockX", lock.x());
            tag.putDouble("LockY", lock.y());
            tag.putDouble("LockZ", lock.z());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        if (tag.contains("GyroMode"))     gyroMode     = tag.getInt  ("GyroMode");
        if (tag.contains("BaseStrength")) baseStrength = tag.getFloat("BaseStrength");
        if (tag.contains("LockW")) {
            lockedRotation = new Quaterniond(
                    tag.getDouble("LockX"), tag.getDouble("LockY"),
                    tag.getDouble("LockZ"), tag.getDouble("LockW"));
        }
    }
}
