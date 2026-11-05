package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Not an assertion test: prints the controller's internal state four times a second while a ship walks, so a stall
 * or wobble can be traced to its cause. Lines starting with "!!" are ticks where the centre of mass was off the
 * planted feet (by the gait's own rule). Skipped in normal runs; run with:
 * <pre>gradlew test -Ptraces --tests "*LocomotionTraceTest*"</pre>
 * and read the output in build/test-results/test/TEST-...LocomotionTraceTest.xml.
 */
@Tag("trace")
class LocomotionTraceTest {

    private static final List<double[]> SQUARE = List.of(new double[]{3, 3}, new double[]{-3, 3}, new double[]{-3, -3}, new double[]{3, -3});
    private static final List<double[]> TRIPOD = List.of(new double[]{3.5, 0}, new double[]{-1.75, 3.03}, new double[]{-1.75, -3.03});
    private static final List<double[]> LOPSIDED = List.of(new double[]{4.5, 2.5}, new double[]{-1.5, 3}, new double[]{-1.5, -2}, new double[]{4.5, -2.5});

    @Test
    void trace() {
        trace("walk", SQUARE, new Drive(new Vector3d(1, 0, 0), 0.5, 0), 8);
        trace("turn", SQUARE, new Drive(new Vector3d(1, 0, 0), 0, 1), 8);
        trace("arc", SQUARE, new Drive(new Vector3d(1, 0, 0), 0.5, 0.6), 8);
        trace("tripod", TRIPOD, new Drive(new Vector3d(1, 0, 0), 0.5, 0), 8);
        trace("lopsided", LOPSIDED, new Drive(new Vector3d(1, 0, 0), 0.5, 0), 8);
    }

    private static void trace(String name, List<double[]> hips, Drive drive, int seconds) {
        Map<Object, LegSpec> legs = SimShip.ringOfLegs(hips, -0.5, 4);
        SimShip ship = new SimShip(60, 6, 1, 6);
        ship.pos.set(0, 2.7, 0);
        Terrain flat = SimShip.heightmap((x, z) -> 0);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        System.out.println("── " + name);
        for (int t = 0; t < 20 * seconds; t++) {
            loco.setDrive(t >= 40 ? drive : Drive.NONE);
            loco.tick(ship.state(), flat, 0.05);
            for (int s = 0; s < 2; s++) ship.step(loco.forces(ship.state(), 0.025), 0.025);   // Sable: 2 substeps a tick
            if (t < 38 || t % 5 != 0) continue;

            ShipState st = ship.state();
            List<Vector3d> down = new ArrayList<>();
            int air = 0;
            for (Leg l : loco.legs()) {
                if (l.stepping) air++;
                else if (l.supporting(FootPlanner.hip(l.spec, st))) down.add(l.planted);
            }
            boolean off = air > 0 && legs.size() > LocomotionTuning.DYNAMIC_MAX_LEGS && (down.size() >= 3
                    ? SupportPolygon.of(down, st.up()).depth(st.com) < -LocomotionTuning.LINE_TOLERANCE * 4
                    : !GaitScheduler.isBalanced(down, st.com, st.up(), 0, 4));
            Vector3d bp = loco.balancePoint();
            String needs = loco.legs().stream()
                    .map(l -> (l.stepping ? "S" : "") + String.format("%.2f", l.need)).collect(Collectors.joining(" "));
            System.out.printf("%st=%.2f x=%.2f vx=%.2f tilt=%.1f wy=%.2f pace=%.2f depth=%.2f shift=%s needs=[%s]%n",
                    off ? "!! " : "   ", t / 20.0, ship.pos.x, ship.vel.x, ship.tiltDegrees(), ship.angVel.y, loco.pace(),
                    loco.balanceDepth(), bp == null ? "-" : String.format("%.2f", bp.distance(ship.pos.x, bp.y, ship.pos.z)), needs);
        }
    }
}
