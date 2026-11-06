package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.item.CoilWeaponItem;
import com.example.aeronautics_ik.registry.ModDamageTypes;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * The Coil Weapon on a mount: same reach, cone, targets, damage, pulse rate and bolts ({@link CoilWeaponItem}). Only the
 * trigger differs. It discharges for as long as it has power, with bolts to everything in its cone.
 */
public final class CoilTurretWeapon implements TurretWeapon {

    private static final int SYNC_TICKS = 2;
    /** Beyond this nothing can be in the cone: the range plus room for a big mob's box. */
    private static final double REACH_SQR = (CoilWeaponItem.RANGE + 6) * (CoilWeaponItem.RANGE + 6);

    @Override
    public void fire(Shot s) {
        if (s.firing() % SYNC_TICKS != 0) return;
        List<LivingEntity> near = new ArrayList<>();
        for (LivingEntity e : TargetScanCache.around(s.level(), s.muzzle())) {
            if (e.distanceToSqr(s.muzzle()) < REACH_SQR && s.turret().targeting().accepts(e)) near.add(e);
        }
        List<LivingEntity> targets = CoilWeaponItem.inCone(s.level(), near, s.muzzle(), s.aim(), s.muzzle(), null);
        if (s.firing() % CoilWeaponItem.PULSE_TICKS == 0) {
            CoilWeaponItem.pulse(s.level(), targets, s.muzzle(), ModDamageTypes.coilDischarge(s.level()));
        }
        s.turret().setArcTargets(targets.stream().mapToInt(LivingEntity::getId).toArray());
    }
}
