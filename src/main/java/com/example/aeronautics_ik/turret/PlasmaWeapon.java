package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.entity.PlasmaBoltEntity;

/** Rapid incendiary bolts at a constant speed. The bolt's flight and impact are in {@link PlasmaBoltEntity}. */
public final class PlasmaWeapon implements TurretWeapon {

    public static final int FIRE_INTERVAL = 4;      // 5 bolts a second

    @Override
    public void fire(Shot s) {
        if (s.firing() % FIRE_INTERVAL != 0) return;
        PlasmaBoltEntity.shoot(s.level(), s.muzzle(), s.aim(), TurretType.PLASMA.range, s.turret().targeting());
    }

    @Override
    public double shotSpeed() {
        return PlasmaBoltEntity.SPEED;
    }
}
