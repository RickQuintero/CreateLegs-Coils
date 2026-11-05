package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Diagnostic trace (no assertions): the showcase's walking robot in the simulator. A torso 3 wide (x), 7 tall
 * (y, hips + 4 torso rows + core + redstone) and 1 deep (z), hips 2 apart at the bottom row, walking +Z.
 * Prints tilt, spin and each leg's state every half second. Run with -Ptraces.
 */
class HumanoidTraceTest {

    @Test
    @Tag("trace")
    void showcaseRobotWalking() {
        run(false);
        run(true);
    }

    /** @param bodySpin hand the forces step the spin in the ship's own axes (a frame mistake), not the world's */
    private static void run(boolean bodySpin) {
        System.out.println("=== forces given " + (bodySpin ? "BODY-frame" : "world-frame") + " spin ===");
        double leg = 6;
        SimShip ship = new SimShip(Double.parseDouble(System.getProperty("mass", "55")), 3, 7, 1);   // the real robot weighs 55 in Sable
        double hipY = -3;
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        Vector3d forward = new Vector3d(0, 0, 1);
        for (int s = -1; s <= 1; s += 2) {
            legs.put(s < 0 ? "L" : "R", new LegSpec(new Vector3d(s, hipY, 0), forward, leg,
                    LocomotionTuning.HUMANOID_HOME_RADIUS, LocomotionTuning.HUMANOID_STAND_HEIGHT));
        }
        double stand = leg * LocomotionTuning.HUMANOID_STAND_HEIGHT - hipY;
        ship.pos.set(0, stand, 0);
        ship.ground = (x, z) -> 0;
        Terrain terrain = SimShip.heightmap(ship.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        Drive walk = new Drive(new Vector3d(0, 0, 1), 1.0, 0);
        for (int t = 0; t < 60 + 20 * 15; t++) {
            loco.setDrive(t >= 60 ? walk : Drive.NONE);
            loco.tick(ship.state(), terrain, 0.05);
            for (int k = 0; k < 2; k++) ship.step(loco.forces(ship.state(bodySpin), 0.025), 0.025);
            if (t % 10 == 0) {
                StringBuilder sb = new StringBuilder(String.format("t=%5.2f pos=(%5.2f %5.2f %5.2f) tilt=%5.1f yaw=%5.2f spin=%5.2f strain=%4.2f pace=%4.2f |",
                        t * 0.05, ship.pos.x, ship.pos.y, ship.pos.z, ship.tiltDegrees(), ship.angVel.y, ship.angVel.length(), loco.strain(), loco.pace()));
                for (Leg l : loco.legs()) {
                    sb.append(String.format(" %s %s need=%4.2f", l.key, l.stepping ? "step" : l.planted != null ? "plant" : "none", l.need));
                }
                System.out.println(sb);
            }
        }
    }
}
