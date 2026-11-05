package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.entity.LegProxyEntity;
import com.example.aeronautics_ik.leg.LegController;
import com.example.aeronautics_ik.registry.ModEntityTypes;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Keeps one client-only {@link LegProxyEntity} per leg on a Sable ship, so ship legs are drawn as entities and get
 * shadows from shader packs (see {@link LegProxyEntity} for why). Legs in the world don't need one: their block
 * entities are already in the shadow pass.
 *
 * <p>Which legs exist comes from {@link ClientLegs} (every walking ship's legs, every tick); a proxy is added for each
 * live one, kept at its hip with its reach as culling box, and removed when the leg stops reporting or its block is
 * gone. A handful of plain entities: nothing per frame beyond drawing the legs, which happened anyway.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class LegProxies {

    private LegProxies() {}

    private static final Map<BlockPos, LegProxyEntity> PROXIES = new HashMap<>();
    private static int nextId = -0x4C45_4700;   // negative ids: never clash with the server's entities
    private static ClientLevel lastLevel;

    /** True when this leg is drawn by its proxy (so its block entity renderer mustn't draw it too). */
    public static boolean drawsLeg(BlockPos anchor) {
        LegProxyEntity e = PROXIES.get(anchor);
        return e != null && !e.isRemoved();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastLevel) {
            PROXIES.clear();   // they went with the old level
            lastLevel = level;
        }
        if (level == null) return;

        for (BlockPos anchor : ClientLegs.snapshot().keySet()) {
            if (ClientLegs.leg(anchor) == null || PROXIES.containsKey(anchor)) continue;
            if (!(level.getBlockEntity(anchor) instanceof LegController)) continue;
            if (LegMesh.renderPose(level, anchor, 1f) == null) continue;   // not on a ship
            LegProxyEntity e = new LegProxyEntity(ModEntityTypes.LEG_PROXY.get(), level);
            e.setId(nextId--);
            e.anchor = anchor.immutable();
            place(e, level, true);
            level.addEntity(e);
            PROXIES.put(e.anchor, e);
        }

        Iterator<Map.Entry<BlockPos, LegProxyEntity>> it = PROXIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, LegProxyEntity> en = it.next();
            LegProxyEntity e = en.getValue();
            boolean alive = ClientLegs.leg(en.getKey()) != null && level.getBlockEntity(en.getKey()) instanceof LegController
                    && !e.isRemoved() && place(e, level, false);
            if (!alive) {
                if (!e.isRemoved()) level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
                it.remove();
            }
        }
    }

    /** Puts the proxy at its leg's hip and sizes its culling box to the leg's reach; false if the ship is gone. */
    private static boolean place(LegProxyEntity e, ClientLevel level, boolean first) {
        Pose3dc pose = LegMesh.renderPose(level, e.anchor, 1f);
        if (pose == null) return false;
        Vector3d hip = pose.transformPosition(new Vector3d(e.anchor.getX() + 0.5, e.anchor.getY() + 0.5, e.anchor.getZ() + 0.5));
        double reach = level.getBlockEntity(e.anchor) instanceof LegController c ? c.legLength() + 3 : 8;
        if (first) e.setPos(hip.x, hip.y, hip.z);
        e.setOldPosAndRot();
        e.setPos(hip.x, hip.y, hip.z);
        e.reach = new AABB(hip.x - reach, hip.y - reach, hip.z - reach, hip.x + reach, hip.y + reach, hip.z + reach);
        return true;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) PROXIES.clear();
    }
}
