package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Leg Power: each leg may carry up to its power times the usual share limit. Power 1 changes nothing; too little
 * power lets the ship sag (and the readout says how much it needs); more power on the overloaded legs only fixes it.
 */
class LegPowerTest {

    private static final double LEG = 6;

    private record Result(double height, double maxRequired, Map<Object, Double> required) {}

    /** Four legs on a 9 x 9 body; {@code powers} per leg; stands 6 s; hull height (box bottom above ground) at the end. */
    private static Result stand(SimShip ship, Map<Object, Double> powers, double[][] hips) {
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        for (int i = 0; i < hips.length; i++) {
            Vector3d hip = new Vector3d(hips[i][0], -ship.half.y, hips[i][1]);
            legs.put("leg" + i, new LegSpec(hip, new Vector3d(hips[i][0], 0, hips[i][1]), LEG).withPower(powers.getOrDefault("leg" + i, 1.0)));
        }
        double stand = LEG * LocomotionTuning.STAND_HEIGHT + ship.half.y;
        ship.pos.set(0, stand, 0);
        ship.ground = (x, z) -> 0;
        Terrain terrain = SimShip.heightmap(ship.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        for (int t = 0; t < 120; t++) {
            loco.tick(ship.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) ship.step(loco.forces(ship.state(), 0.025), 0.025);
        }
        double max = loco.requiredPower().values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        Result r = new Result(ship.pos.y - ship.half.y, max, loco.requiredPower());
        System.out.println("power: " + powers + " -> " + r);
        return r;
    }

    private static final double[][] SQUARE = {{4, 4}, {-4, 4}, {-4, -4}, {4, -4}};

    @Test
    void defaultPowerHoldsTheShipAsBefore() {
        Result r = stand(new SimShip(400, 9, 2, 9), Map.of(), SQUARE);
        assertEquals(LEG * LocomotionTuning.STAND_HEIGHT, r.height(), 0.3, "stands at its height: " + r);
        assertTrue(r.maxRequired() < 0.9, "legs well within power 1: " + r);
    }

    @Test
    void tooLittlePowerSagsAndSaysWhatItNeeds() {
        Map<Object, Double> weak = Map.of("leg0", 0.25, "leg1", 0.25, "leg2", 0.25, "leg3", 0.25);
        Result r = stand(new SimShip(400, 9, 2, 9), weak, SQUARE);
        assertTrue(r.height() < LEG * LocomotionTuning.STAND_HEIGHT - 0.5, "sags under its weight: " + r);
        assertTrue(r.maxRequired() > 0.25, "readout: needs more than it has: " + r);
    }

    @Test
    void morePowerOnTheOverloadedLegsOnlyFixesALopsidedShip() {
        // A castle whose heavy end sits over two of its eight legs: those two carry almost all of it, far more than
        // three times an even share (the usual limit), while the other six barely touch.
        double[][] lopsided = {{0.5, 3}, {0.5, -3}, {-9, -7.5}, {-9, -4.5}, {-9, -1.5}, {-9, 1.5}, {-9, 4.5}, {-9, 7.5}};
        Result plain = stand(new SimShip(400, 20, 2, 16), Map.of(), lopsided);
        Map<Object, Double> boosted = new LinkedHashMap<>();
        for (Map.Entry<Object, Double> e : plain.required().entrySet()) {
            if (e.getValue() > 0.9) boosted.put(e.getKey(), Math.ceil(e.getValue() * 1.2 * 4) / 4);
        }
        System.out.println("lopsided: boosted " + boosted);
        assertTrue(plain.maxRequired() > 1, "the heavy end's legs need more than the usual limit: " + plain);
        assertTrue(boosted.size() <= 2, "only the overloaded legs: " + boosted);
        Result fixed = stand(new SimShip(400, 20, 2, 16), boosted, lopsided);
        assertTrue(fixed.height() > plain.height() + 0.3, "stands higher with power where it's needed: " + plain + " -> " + fixed);
        assertEquals(LEG * LocomotionTuning.STAND_HEIGHT, fixed.height(), 0.4, "back at its height: " + fixed);
    }
}
