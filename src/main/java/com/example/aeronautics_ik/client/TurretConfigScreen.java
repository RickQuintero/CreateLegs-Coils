package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.network.OpenTurretConfigPacket;
import com.example.aeronautics_ik.network.TurretConfigUpdatePacket;
import com.example.aeronautics_ik.turret.TargetFilter;
import com.example.aeronautics_ik.turret.TurretAim;
import com.example.aeronautics_ik.turret.TurretType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** A turret's settings: what it shoots, where it points when it has nothing to shoot at, and the laser's mode. */
public class TurretConfigScreen extends Screen {

    private static final int W = 260, ROW = 24, ANGLE_STEP = 15;

    private final BlockPos pos;
    private final TurretType type;
    private int categories;
    private float restYaw, restPitch;
    private boolean explosive;
    private int gx, gy, h;

    public TurretConfigScreen(OpenTurretConfigPacket pkt, TurretType type) {
        super(Component.translatable("block.aeronautics_ik." + type.id + "_turret"));
        this.pos = pkt.pos();
        this.type = type;
        this.categories = pkt.categories();
        this.restYaw = pkt.restYaw();
        this.restPitch = pkt.restPitch();
        this.explosive = pkt.explosive();
    }

    @Override
    protected void init() {
        h = 164 + (type == TurretType.LASER ? ROW : 0);
        gx = (width - W) / 2;
        gy = (height - h) / 2;
        int y = gy + 28;
        y = toggle(y, "players", TargetFilter.PLAYERS);
        y = toggle(y, "hostiles", TargetFilter.HOSTILES);
        y = toggle(y, "animals", TargetFilter.ANIMALS);
        y = angle(y, "forward_yaw", () -> restYaw, v -> restYaw = (float) TurretAim.wrap(v));
        y = angle(y, "forward_pitch", () -> restPitch, v -> restPitch = (float) TurretAim.clampPitch(v));
        if (type == TurretType.LASER) {
            addRenderableWidget(Button.builder(modeLabel(), b -> {
                explosive = !explosive;
                b.setMessage(modeLabel());
            }).bounds(gx + 8, y, W - 16, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.aeronautics_ik.save"), b -> {
            PacketDistributor.sendToServer(new TurretConfigUpdatePacket(pos, categories, restYaw, restPitch, explosive));
            onClose();
        }).bounds(gx + 8, gy + h - 26, W - 16, 20).build());
    }

    private Component modeLabel() {
        return Component.translatable("gui.aeronautics_ik.turret.mode." + (explosive ? "explosive" : "incendiary"));
    }

    private Component toggleLabel(String name, int bit) {
        return Component.translatable("gui.aeronautics_ik.turret." + name).append(": ")
                .append(Component.translatable("gui.aeronautics_ik.turret." + ((categories & bit) != 0 ? "on" : "off")));
    }

    private int toggle(int y, String name, int bit) {
        addRenderableWidget(Button.builder(toggleLabel(name, bit), b -> {
            categories ^= bit;
            b.setMessage(toggleLabel(name, bit));
        }).bounds(gx + 8, y, W - 16, 20).build());
        return y + ROW - 2;
    }

    private int angle(int y, String name, java.util.function.Supplier<Float> get, java.util.function.Consumer<Double> set) {
        addRenderableWidget(Button.builder(Component.literal("-"), b -> set.accept(get.get() - (double) ANGLE_STEP)).bounds(gx + W - 88, y + 1, 18, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> set.accept(get.get() + (double) ANGLE_STEP)).bounds(gx + W - 26, y + 1, 18, 18).build());
        labels.add(new Label(y, "gui.aeronautics_ik.turret." + name, get));
        return y + ROW - 2;
    }

    private record Label(int y, String key, java.util.function.Supplier<Float> value) {}
    private final java.util.List<Label> labels = new java.util.ArrayList<>();

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        g.fill(gx, gy, gx + W, gy + h, 0xFF060D22);
        g.fill(gx + 1, gy + 1, gx + W - 1, gy + h - 1, 0xFF0A1535);
        int border = 0xFF1644A8;
        g.hLine(gx, gx + W - 1, gy, border);
        g.hLine(gx, gx + W - 1, gy + h - 1, border);
        g.vLine(gx, gy, gy + h - 1, border);
        g.vLine(gx + W - 1, gy, gy + h - 1, border);
        g.drawCenteredString(font, title, gx + W / 2, gy + 8, 0xFF5AB4FF);
        g.hLine(gx + 4, gx + W - 5, gy + 21, 0xFF1A3870);
        super.render(g, mx, my, pt);
        for (Label l : labels) {
            g.drawString(font, Component.translatable(l.key()), gx + 10, l.y() + 6, 0xFFDDDDFF, true);
            String v = Math.round(l.value().get()) + "°";
            g.drawCenteredString(font, v, gx + W - 48, l.y() + 6, 0xFF66CCFF);
        }
    }

    @Override
    protected void rebuildWidgets() {
        labels.clear();
        super.rebuildWidgets();
    }

    @Override public boolean isPauseScreen() { return false; }
}
