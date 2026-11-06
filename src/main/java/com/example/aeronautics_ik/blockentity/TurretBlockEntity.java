package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.block.TurretBlock;
import com.example.aeronautics_ik.network.TurretStatePacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.example.aeronautics_ik.turret.CoilTurretWeapon;
import com.example.aeronautics_ik.turret.LaserWeapon;
import com.example.aeronautics_ik.turret.PlasmaWeapon;
import com.example.aeronautics_ik.turret.TurretAim;
import com.example.aeronautics_ik.turret.TurretFrame;
import com.example.aeronautics_ik.turret.TurretMount;
import com.example.aeronautics_ik.turret.TurretTargeting;
import com.example.aeronautics_ik.turret.TurretType;
import com.example.aeronautics_ik.turret.TurretWeapon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;

/**
 * All three turrets: {@link TurretTargeting} aims, a {@link TurretWeapon} fires, and this holds them together.
 *
 * Runs on the ordinary block entity ticker, which also ticks blocks on ships, so ground and ship share one path. An
 * unpowered turret that has settled returns from {@link #serverTick} at once. Clients get a small packet while the
 * head moves or the weapon runs, and nothing otherwise; they turn the head smoothly between packets themselves.
 */
public class TurretBlockEntity extends BlockEntity {

    private static final int SYNC_INTERVAL = 2;
    /** While firing, the state goes out at least this often, so clients know the weapon is still running. */
    private static final int HEARTBEAT = 4;

    private final TurretTargeting targeting = new TurretTargeting();
    private TurretWeapon weapon;
    private boolean laserExplosive;

    private int firing = -1;                 // ticks into this firing run; -1 while not firing
    private float beamLength;
    private int[] arcTargets = new int[0];

    private float sentYaw, sentPitch, sentBeam;
    private boolean sentFiring;
    private int[] sentTargets = new int[0];
    private int sinceSync;

    // Client: where the head is drawn, and where the server says it should be
    public float yaw, yawO, pitch, pitchO, serverYaw, serverPitch;
    private boolean clientPlaced;
    public boolean clientFiring;
    public float clientBeam;

    public TurretBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TURRET.get(), pos, state);
    }

    public TurretType type() {
        return ((TurretBlock) getBlockState().getBlock()).type();
    }

    public TurretFrame frame() {
        Direction up = getBlockState().getValue(TurretBlock.FACING);
        return TurretFrame.forUp(up.getStepX(), up.getStepY(), up.getStepZ());
    }

    private TurretWeapon weapon() {
        if (weapon == null) {
            weapon = switch (type()) {
                case PLASMA -> new PlasmaWeapon();
                case LASER -> new LaserWeapon();
                case COIL -> new CoilTurretWeapon();
            };
        }
        return weapon;
    }

    public TurretTargeting targeting() { return targeting; }
    public boolean laserExplosive() { return laserExplosive; }
    public void setBeamLength(float length) { beamLength = length; }
    public void setArcTargets(int[] ids) { arcTargets = ids; }
    public boolean isFiring() { return firing >= 0; }
    public float beamLength() { return beamLength; }
    public int[] arcTargets() { return arcTargets; }

    // ── Server ──────────────────────────────────────────────────────────────

    public void serverTick(ServerLevel level) {
        boolean powered = getBlockState().getValue(TurretBlock.POWERED);
        if (!powered && firing < 0 && targeting.atRest()) return;

        TurretMount mount = TurretMount.of(level, worldPosition, frame());
        boolean moved = targeting.tick(level, mount, type(), powered, worldPosition.hashCode(), weapon().shotSpeed());

        if (powered && (targeting.aligned() || firing >= 0)) {
            firing++;
            Vec3 aim = mount.toWorld(TurretAim.direction(targeting.yaw(), targeting.pitch()));
            weapon().fire(new TurretWeapon.Shot(level, this, mount.pivot().add(aim.scale(type().muzzle)), aim, targeting.target(), firing));
        } else {
            firing = -1;
            beamLength = 0;
            arcTargets = new int[0];
        }
        if (moved) setChanged();
        sync(level, mount);
    }

    private void sync(ServerLevel level, TurretMount mount) {
        boolean on = firing >= 0;
        sinceSync++;
        boolean stateChanged = on != sentFiring || !Arrays.equals(arcTargets, sentTargets);
        boolean aimChanged = Math.abs(TurretAim.wrap(targeting.yaw() - sentYaw)) > 0.2 || Math.abs(targeting.pitch() - sentPitch) > 0.2
                || Math.abs(beamLength - sentBeam) > 0.2;
        if (!stateChanged && !(aimChanged && sinceSync >= SYNC_INTERVAL) && !(on && sinceSync >= HEARTBEAT)) return;
        sinceSync = 0;
        sentYaw = targeting.yaw();
        sentPitch = targeting.pitch();
        sentBeam = beamLength;
        sentFiring = on;
        sentTargets = arcTargets;
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(BlockPos.containing(mount.pivot())),
                new TurretStatePacket(worldPosition, sentYaw, sentPitch, on, sentBeam, sentTargets));
    }

    /** From the screen. */
    public void applyConfig(int categories, float restYaw, float restPitch, boolean explosive) {
        targeting.configure(categories, restYaw, restPitch);
        laserExplosive = explosive;
        setChanged();
    }

    // ── Client ──────────────────────────────────────────────────────────────

    public void clientTick() {
        if (!clientPlaced) {
            clientPlaced = true;
            yaw = yawO = serverYaw = targeting.yaw();
            pitch = pitchO = serverPitch = targeting.pitch();
        }
        yawO = yaw;
        pitchO = pitch;
        // A little faster than the real head, so the drawn one never falls behind between packets.
        double speed = type().turnSpeed * 1.25;
        yaw = (float) TurretAim.stepYaw(yaw, serverYaw, speed);
        pitch = (float) TurretAim.stepPitch(pitch, serverPitch, speed);
    }

    public void clientState(float yaw, float pitch, boolean firing, float beam) {
        clientPlaced = true;
        serverYaw = yaw;
        serverPitch = pitch;
        clientFiring = firing;
        clientBeam = beam;
    }

    // ── Saving ──────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        targeting.save(tag);
        tag.putBoolean("LaserExplosive", laserExplosive);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        targeting.load(tag);
        laserExplosive = tag.getBoolean("LaserExplosive");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
