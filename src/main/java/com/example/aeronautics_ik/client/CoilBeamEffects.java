package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.sound.CoilWeaponSoundInstance;
import com.example.aeronautics_ik.item.CoilWeaponItem;
import com.example.aeronautics_ik.network.CoilBeamPacket;
import com.example.aeronautics_ik.registry.ModParticles;
import com.example.aeronautics_ik.registry.ModSounds;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.io.Reader;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Client side of the Coil Weapon: what each firing player is arcing at, and the effects around it.
 *
 * Everything reuses the Electro Lift Coil's systems: bolts are built by {@link ElectricArcRenderer#buildBolt}
 * (same fractal branches and colours, drawn in the same render pass), sparks are the coil's ELECTRIC_ARC
 * particle, and the sounds are the coil's hum, spark and discharge.
 *
 * Where bolts start: the real muzzle of the rendered weapon, not a point near the camera. Whenever a firing
 * shooter's weapon is drawn, the same transforms vanilla used to draw it are replayed (the player model's arm
 * pose, the item-in-hand transform, the item model's own display transform) and applied to the model's
 * "muzzle" element, read from models/item/coil_weapon.json so it follows edits made in Blockbench.
 * The camera only decides the direction: the server aims with the player's look, and idle arcs reach along it.
 *
 * World raycasts happen here on the game thread (client tick), never on the render thread, for the same
 * Sable reason the arc renderer documents.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, value = Dist.CLIENT)
public final class CoilBeamEffects {

    private CoilBeamEffects() {}

    /** A beam stops if no update arrives for this long (the server sends one every 2 ticks). */
    private static final long TTL_MS = 300;
    /** With nothing to hit, the arcs only sputter this far ahead of the muzzle. */
    static final double SPUTTER_RANGE = 3.5;
    /** Movement while firing: vanilla slows item use to 20%; we bring it back up to 70% (no sprinting). */
    private static final float FIRING_MOVE_SPEED = 0.7f;

    private static final class Beam {
        int[] targets = new int[0];
        long lastUpdate;
        Vec3 sputterEnd;                       // where idle arcs reach, computed each client tick
        CoilWeaponSoundInstance hum;
    }

    private static final Map<Integer, Beam> BEAMS = new HashMap<>();
    private static final Random RNG = new Random();

    // ── Muzzle tracking ─────────────────────────────────────────────────────

    private static final ResourceLocation MODEL_JSON =
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "models/item/coil_weapon.json");
    /** A captured muzzle is trusted for this long; after that the shooter probably isn't on screen. */
    private static final long CAPTURE_TTL_NS = 250_000_000L;

    private record Captured(Vec3 pos, long nanos) {}

    /** Third person and other players: muzzle in world space, captured when the shooter was rendered. */
    private static final Map<Integer, Captured> RENDERED_MUZZLE = new HashMap<>();
    /** First person: muzzle in the world camera's view space (x right, y up, -z ahead), from the hand render. */
    private static Vector3f firstPersonMuzzle;
    private static long firstPersonNanos;
    /** Vertical FOVs of the world and of the first-person hand (vanilla draws the hand with a fixed 70°). */
    private static double worldFov = 70, handFov = 70;
    /** The muzzle point in item model space (blocks), from the model file. */
    private static Vector3f muzzleLocal;

    // ── Packet ───────────────────────────────────────────────────────────────

    public static void receive(CoilBeamPacket pkt) {
        if (!pkt.active()) {
            Beam gone = BEAMS.remove(pkt.shooterId());
            if (gone != null && gone.hum != null) gone.hum.fadeOut();
            return;
        }
        Beam beam = BEAMS.computeIfAbsent(pkt.shooterId(), id -> new Beam());
        if (pkt.targetIds().length > beam.targets.length) playAt(beamTargetPoint(pkt.targetIds()), ModSounds.COIL_DISCHARGE.get(), 0.35f, 1.1f);
        beam.targets = pkt.targetIds();
        beam.lastUpdate = System.currentTimeMillis();
    }

    public static boolean hasBeams() {
        return !BEAMS.isEmpty();
    }

    public static boolean isFiring(int shooterId) {
        return BEAMS.containsKey(shooterId);
    }

    // ── Client tick: expiry, idle arc reach, sparks, sounds ────────────────

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (BEAMS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        long now = System.currentTimeMillis();
        BEAMS.entrySet().removeIf(e -> {
            boolean dead = level == null || now - e.getValue().lastUpdate > TTL_MS || level.getEntity(e.getKey()) == null;
            if (dead && e.getValue().hum != null) e.getValue().hum.fadeOut();
            return dead;
        });
        RENDERED_MUZZLE.keySet().retainAll(BEAMS.keySet());
        if (level == null) return;

        for (Map.Entry<Integer, Beam> e : BEAMS.entrySet()) {
            Entity shooter = level.getEntity(e.getKey());
            if (!(shooter instanceof LivingEntity living)) continue;
            Beam beam = e.getValue();
            Vec3 muzzle = muzzle(living, 1f);

            if (beam.hum == null || beam.hum.isStopped()) {
                beam.hum = new CoilWeaponSoundInstance(living);
                mc.getSoundManager().play(beam.hum);
            }

            // Idle reach: a few blocks ahead, or the wall in front.
            Vec3 ahead = muzzle.add(living.getViewVector(1f).scale(SPUTTER_RANGE));
            BlockHitResult hit = level.clip(new ClipContext(muzzle, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, living));
            beam.sputterEnd = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : ahead;

            sparks(level, muzzle, 1);
            boolean anyTarget = false;
            for (int id : beam.targets) {
                if (level.getEntity(id) instanceof LivingEntity t && t.isAlive()) {
                    sparks(level, t.getBoundingBox().getCenter(), 3);
                    anyTarget = true;
                }
            }
            if (!anyTarget && hit.getType() == HitResult.Type.BLOCK) sparks(level, beam.sputterEnd, 2);

            if (RNG.nextFloat() < (anyTarget ? 0.35f : 0.15f)) {
                playAt(anyTarget ? beamTargetPoint(beam.targets) : beam.sputterEnd, ModSounds.COIL_SPARK.get(),
                        0.25f + RNG.nextFloat() * 0.15f, 0.9f + RNG.nextFloat() * 0.4f);
            }
        }
    }

    /** ELECTRIC_ARC sparks thrown outward from a point (same particle the coils and superconductors use). */
    static void sparks(ClientLevel level, Vec3 at, int count) {
        for (int i = 0; i < count; i++) {
            level.addParticle(ModParticles.ELECTRIC_ARC.get(), at.x, at.y, at.z,
                    (RNG.nextDouble() - 0.5) * 0.35, RNG.nextDouble() * 0.2, (RNG.nextDouble() - 0.5) * 0.35);
        }
    }

    private static Vec3 beamTargetPoint(int[] targets) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            for (int id : targets) {
                if (level.getEntity(id) instanceof LivingEntity t) return t.getBoundingBox().getCenter();
            }
        }
        Player p = Minecraft.getInstance().player;
        return p != null ? p.position() : Vec3.ZERO;
    }

    static void playAt(Vec3 pos, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.PLAYERS,
                volume, pitch, SoundInstance.createUnseededRandom(), pos.x, pos.y, pos.z));
    }

    // ── Render (called from ElectricArcRenderer, same pass as the coil arcs) ─

    /** Adds this frame's bolts for every firing player to {@code out}. */
    public static void buildBeams(List<float[]> out, float partialTick, long gameTime) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Map.Entry<Integer, Beam> e : BEAMS.entrySet()) {
            if (!(level.getEntity(e.getKey()) instanceof LivingEntity shooter)) continue;
            Beam beam = e.getValue();
            Vec3 muzzle = muzzle(shooter, partialTick);
            drawBolts(out, muzzle, beam.targets, beam.sputterEnd, e.getKey(), partialTick, gameTime);
        }
    }

    /** One shooter's bolts this frame: to each target, or short sputtering arcs when it has none. Shared with Coil Turrets. */
    static void drawBolts(List<float[]> out, Vec3 muzzle, int[] targets, @Nullable Vec3 sputterEnd, long key, float partialTick, long gameTime) {
        ClientLevel level = Minecraft.getInstance().level;
        long flicker = gameTime;                          // new bolt shapes every tick
        int drawn = 0;
        for (int id : targets) {
            if (!(level.getEntity(id) instanceof LivingEntity t) || !t.isAlive()) continue;
            Vec3 end = t.getPosition(partialTick).add(0, t.getBbHeight() * 0.55, 0);
            long seed = (flicker * 0x9E3779B97F4A7C15L) ^ (key << 16) ^ t.getId();
            ElectricArcRenderer.buildBolt(out, muzzle, end, seed, 1.0f);
            ElectricArcRenderer.buildBolt(out, muzzle, end, seed * 31 + 7, 0.45f);   // second, fainter strand
            drawn++;
        }
        if (drawn == 0 && sputterEnd != null) {
            // Nothing to hit: two or three short arcs licking a few blocks ahead.
            Random r = new Random(flicker * 0x2545F4914F6CDD1DL ^ key);
            Vec3 reach = sputterEnd.subtract(muzzle);
            int arcs = 2 + r.nextInt(2);
            for (int a = 0; a < arcs; a++) {
                double len = 0.45 + r.nextDouble() * 0.55;
                Vec3 jitter = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5).scale(0.9);
                ElectricArcRenderer.buildBolt(out, muzzle, muzzle.add(reach.scale(len)).add(jitter), r.nextLong(), 0.8f);
            }
        }
    }

    /**
     * Where the bolts leave the gun this frame: the muzzle of the weapon as it was actually drawn
     * (first-person hand, or the shooter's body in third person). Falls back to an estimate from the
     * shooter's body, never the camera, when the weapon wasn't drawn recently (shooter off screen).
     */
    static Vec3 muzzle(LivingEntity shooter, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        boolean firstPerson = shooter == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
        if (firstPerson) {
            if (firstPersonMuzzle != null && now - firstPersonNanos < CAPTURE_TTL_NS) {
                return viewToWorld(mc.gameRenderer.getMainCamera(), firstPersonMuzzle);
            }
        } else {
            Captured c = RENDERED_MUZZLE.get(shooter.getId());
            if (c != null && now - c.nanos() < CAPTURE_TTL_NS) return c.pos();
        }
        return estimateMuzzle(shooter, partialTick);
    }

    /** Body-based estimate: in front of the weapon hand at chest height, following the body's facing. */
    private static Vec3 estimateMuzzle(LivingEntity shooter, float partialTick) {
        float yaw = Mth.rotLerp(partialTick, shooter.yBodyRotO, shooter.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double side = weaponArm(shooter) == HumanoidArm.RIGHT ? 1 : -1;
        return shooter.getPosition(partialTick).add(0, shooter.getBbHeight() * 0.62, 0)
                .add(forward.scale(1.25)).add(right.scale(0.36 * side));
    }

    /** First person: the hand's view-space point → world, through the current camera. */
    private static Vec3 viewToWorld(Camera camera, Vector3f v) {
        Vector3f look = camera.getLookVector(), up = camera.getUpVector(), left = camera.getLeftVector();
        return camera.getPosition()
                .add(-left.x() * v.x() + up.x() * v.y() - look.x() * v.z(),
                     -left.y() * v.x() + up.y() * v.y() - look.y() * v.z(),
                     -left.z() * v.x() + up.z() * v.y() - look.z() * v.z());
    }

    private static HumanoidArm weaponArm(LivingEntity shooter) {
        InteractionHand hand = weaponHand(shooter);
        return hand == InteractionHand.MAIN_HAND ? shooter.getMainArm() : shooter.getMainArm().getOpposite();
    }

    private static InteractionHand weaponHand(LivingEntity shooter) {
        if (shooter.isUsingItem() && shooter.getUseItem().getItem() instanceof CoilWeaponItem) return shooter.getUsedItemHand();
        return shooter.getOffhandItem().getItem() instanceof CoilWeaponItem
                && !(shooter.getMainHandItem().getItem() instanceof CoilWeaponItem)
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** Third person: replay how the shooter's weapon was just drawn and record its muzzle. */
    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity shooter = event.getEntity();
        if (!BEAMS.containsKey(shooter.getId())) return;
        if (!(event.getRenderer().getModel() instanceof ArmedModel armed)) return;
        InteractionHand hand = weaponHand(shooter);
        ItemStack stack = shooter.getItemInHand(hand);
        if (!(stack.getItem() instanceof CoilWeaponItem)) return;

        Minecraft mc = Minecraft.getInstance();
        float pt = event.getPartialTick();
        HumanoidArm arm = weaponArm(shooter);
        boolean left = arm == HumanoidArm.LEFT;

        // Built from the entity itself (not the event's stack), so a shader mod's shadow pass can't skew it.
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        @SuppressWarnings({"unchecked", "rawtypes"})
        Vec3 offset = ((EntityRenderer) event.getRenderer()).getRenderOffset(shooter, pt);
        PoseStack ps = new PoseStack();
        ps.translate(Mth.lerp(pt, shooter.xOld, shooter.getX()) - cam.x + offset.x,
                     Mth.lerp(pt, shooter.yOld, shooter.getY()) - cam.y + offset.y,
                     Mth.lerp(pt, shooter.zOld, shooter.getZ()) - cam.z + offset.z);
        // LivingEntityRenderer: scale, body yaw, flip into model space, player scale, model origin
        float scale = shooter.getScale();
        ps.scale(scale, scale, scale);
        ps.mulPose(Axis.YP.rotationDegrees(180.0f - Mth.rotLerp(pt, shooter.yBodyRotO, shooter.yBodyRot)));
        ps.scale(-1.0f, -1.0f, 1.0f);
        if (shooter instanceof Player) ps.scale(0.9375f, 0.9375f, 0.9375f);
        ps.translate(0.0f, -1.501f, 0.0f);
        // The arm exactly as the model was just posed for this entity
        armed.translateToHand(arm, ps);
        // ItemInHandLayer
        ps.mulPose(Axis.XP.rotationDegrees(-90.0f));
        ps.mulPose(Axis.YP.rotationDegrees(180.0f));
        ps.translate((left ? -1 : 1) / 16.0f, 0.125f, -0.625f);
        // ItemRenderer: the model's own display transform, then centre it
        BakedModel model = mc.getItemRenderer().getModel(stack, shooter.level(), shooter, shooter.getId());
        model.applyTransform(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, ps, left);
        ps.translate(-0.5f, -0.5f, -0.5f);

        Vector3f p = ps.last().pose().transformPosition(new Vector3f(muzzleLocal()));
        RENDERED_MUZZLE.put(shooter.getId(), new Captured(cam.add(p.x(), p.y(), p.z()), System.nanoTime()));
    }

    /** First person: replay the held-item transform and record the muzzle in view space. */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof CoilWeaponItem)) return;
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return;
        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean left = arm == HumanoidArm.LEFT;

        PoseStack ps = new PoseStack();
        ps.last().pose().set(event.getPoseStack().last().pose());          // camera sway and bobbing included
        ps.translate((left ? -1 : 1) * 0.56f, -0.52f + event.getEquipProgress() * -0.6f, -0.72f);   // ItemInHandRenderer
        BakedModel model = mc.getItemRenderer().getModel(stack, player.level(), player, player.getId());
        model.applyTransform(left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, ps, left);
        ps.translate(-0.5f, -0.5f, -0.5f);

        Vector3f v = ps.last().pose().transformPosition(new Vector3f(muzzleLocal()));
        // The hand is drawn with its own projection; move the point to the same spot on screen under the world's FOV.
        float k = (float) (Math.tan(Math.toRadians(worldFov) / 2) / Math.tan(Math.toRadians(handFov) / 2));
        firstPersonMuzzle = new Vector3f(v.x() * k, v.y() * k, v.z());
        firstPersonNanos = System.nanoTime();
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov()) worldFov = event.getFOV();
        else handFov = event.getFOV();
    }

    /** The muzzle in item model space: front face of the element named "muzzle" (else the front-most element). */
    private static Vector3f muzzleLocal() {
        if (muzzleLocal == null) muzzleLocal = readMuzzle();
        return muzzleLocal;
    }

    /** Re-read on resource reload, so a model re-exported from Blockbench moves the muzzle with it. */
    public static void clearModelCache() {
        muzzleLocal = null;
    }

    private static Vector3f readMuzzle() {
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(MODEL_JSON)) {
            JsonArray elements = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements");
            JsonObject best = null;
            for (JsonElement je : elements) {
                JsonObject el = je.getAsJsonObject();
                if (el.has("name") && "muzzle".equals(el.get("name").getAsString())) { best = el; break; }
                if (best == null || el.getAsJsonArray("from").get(2).getAsFloat() < best.getAsJsonArray("from").get(2).getAsFloat()) best = el;
            }
            JsonArray from = best.getAsJsonArray("from"), to = best.getAsJsonArray("to");
            return new Vector3f((from.get(0).getAsFloat() + to.get(0).getAsFloat()) / 32f,
                                (from.get(1).getAsFloat() + to.get(1).getAsFloat()) / 32f,
                                Math.min(from.get(2).getAsFloat(), to.get(2).getAsFloat()) / 16f);
        } catch (Exception e) {
            AeronauticsIK.LOGGER.warn("[CoilBeamEffects] Couldn't read the muzzle from {}; using the default", MODEL_JSON, e);
            return new Vector3f(0.5f, 0.5f, -6f / 16f);
        }
    }

    // ── Movement while firing ───────────────────────────────────────────────

    /** Vanilla scales movement to 20% while using an item; undo most of that for the Coil Weapon. */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        Player player = event.getEntity();
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof CoilWeaponItem && !player.isPassenger()) {
            float boost = FIRING_MOVE_SPEED / 0.2f;
            event.getInput().leftImpulse *= boost;
            event.getInput().forwardImpulse *= boost;
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            BEAMS.clear();
            RENDERED_MUZZLE.clear();
        }
    }
}
