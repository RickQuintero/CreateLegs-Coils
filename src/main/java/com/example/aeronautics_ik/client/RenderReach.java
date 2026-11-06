package com.example.aeronautics_ik.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * How far off block entity renderers keep drawing models that are part of a ship's look: Electro Lift Coils, Heavy
 * Electro Lifts and turret heads. Without this they stop at the renderer's view distance (vanilla's 64 blocks) while the
 * ship's own blocks stay visible for as long as Sable tracks the ship.
 *
 * The distance is exactly that: Sable's tracking range, or the render distance if that's further. It costs nothing where
 * nothing is left to draw: a ship past the tracking range isn't on the client at all, and on the ground the chunk's own
 * visibility still applies.
 *
 * Sable's ship renderers call every block entity of a ship with no view check, so behind the camera would all be drawn
 * too, at any distance. Beyond {@link #NEAR} this tests the model against the view, using the ship's real position. Closer
 * than that nothing changes: shader packs draw shadows from those, whether the camera sees them or not.
 */
public final class RenderReach {

    /** Inside this, models draw as they always have, with all their effects. */
    public static final double NEAR = 64;

    private static boolean near = true;

    /** For the test bench: models let through. */
    public static int drawn;

    private RenderReach() {}

    public static int viewDistance() {
        int chunks = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16;
        return Math.max(chunks, (int) Math.ceil(SableConfig.SUB_LEVEL_TRACKING_RANGE.getAsDouble()));
    }

    /**
     * For a renderer's {@code shouldRender}.
     *
     * @param camera in the block's frame, as the renderer is given it: Sable moves it into the ship's plot
     * @param radius reaches everything the model can do from the block's centre, whichever way it turns
     */
    public static boolean shouldRender(BlockEntity be, Vec3 camera, double radius) {
        Vec3 centre = Vec3.atCenterOf(be.getBlockPos());
        double distSqr = centre.distanceToSqr(camera);
        double view = viewDistance();
        near = distSqr < NEAR * NEAR;
        boolean draw = distSqr < view * view && (near || inView(be, centre, radius));
        if (draw) drawn++;
        return draw;
    }

    private static boolean inView(BlockEntity be, Vec3 centre, double radius) {
        ClientSubLevel ship = Sable.HELPER.getContainingClient(be);
        if (ship == null) return true;      // on the ground the game has checked this already
        Vector3d c = ship.renderPose().transformPosition(new Vector3d(centre.x, centre.y, centre.z));
        return Minecraft.getInstance().levelRenderer.getFrustum().isVisible(
                new AABB(c.x - radius, c.y - radius, c.z - radius, c.x + radius, c.y + radius, c.z + radius));
    }

    /** Whether the model about to draw is close: {@link #shouldRender} has just been asked about it. */
    public static boolean near() {
        return near;
    }
}
