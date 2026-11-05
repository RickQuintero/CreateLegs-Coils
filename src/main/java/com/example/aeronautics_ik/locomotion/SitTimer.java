package com.example.aeronautics_ik.locomotion;

/**
 * The sit command of a Locomotion Core: sit while the signal is on, and stay down at least
 * {@link LocomotionTuning#SIT_HOLD_TICKS} after it goes off. The signal coming back restarts the hold.
 */
public final class SitTimer {

    private long until = Long.MIN_VALUE;

    /** @return whether the ship should be sitting at {@code gameTime}, given the signal now */
    public boolean update(boolean signal, long gameTime) {
        if (signal) until = gameTime + LocomotionTuning.SIT_HOLD_TICKS;
        return signal || gameTime < until;
    }
}
