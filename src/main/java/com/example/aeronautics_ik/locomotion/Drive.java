package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * What the Locomotion Core asks for: walk along a ship-local direction at a fraction of full speed, and turn.
 * {@link #NONE} means no core: the feet only hold the ship in place, so thrusters can still push it around.
 *
 * @param forwardLocal ship-local walking direction (ignored when {@code speed} is 0)
 * @param speed        0..1 of full walking speed
 * @param turn         -1..1 of full turning speed, positive = turn left (counter-clockwise from above)
 */
public record Drive(Vector3dc forwardLocal, double speed, double turn) {

    public static final Drive NONE = new Drive(new Vector3d(0, 0, -1), 0, 0);

    public Drive {
        forwardLocal = new Vector3d(forwardLocal);
        speed = Math.max(0, Math.min(1, speed));
        turn = Math.max(-1, Math.min(1, turn));
    }

    public boolean active() {
        return this != NONE;
    }
}
