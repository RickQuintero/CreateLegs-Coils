package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.network.GyroConfigUpdatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * GUI for the Advanced Gyroscope.
 *
 * Top section: two mode buttons — Gyroscope (yaw-free world alignment) and
 * Inertial Damper (locks to snapshotted orientation on redstone activation).
 * The active mode is highlighted with a bright border.
 *
 * Bottom section: ±10 % buttons for base correction strength (10 – 100 %).
 * Redstone signal still scales on top: effective = strength × (signal / 15).
 */
public class AdvancedGyroscopeScreen extends Screen {

    private static final int W    = 280;
    private static final int H    = 160;

    private static final int COLOR_BG        = 0xFF060D22;
    private static final int COLOR_BG_INNER  = 0xFF0A1535;
    private static final int COLOR_BORDER    = 0xFF1644A8;
    private static final int COLOR_TITLE     = 0xFF5AB4FF;
    private static final int COLOR_LABEL     = 0xFFDDDDFF;
    private static final int COLOR_VALUE     = 0xFF66CCFF;
    private static final int COLOR_DESC      = 0xFF3A7FCC;
    private static final int COLOR_ACTIVE_HL = 0x441644A8;

    private static final String[] MODE_NAMES = { "Gyroscope", "Inertial Damper" };
    private static final String[] MODE_DESC  = {
            "Aligns ship to world Up. Yaw is free.",
            "Locks to orientation at redstone activation."
    };

    private final BlockPos gyroPos;
    private int   gyroMode;
    private float baseStrength;

    private int gx, gy;

    public AdvancedGyroscopeScreen(BlockPos pos, int gyroMode, float baseStrength) {
        super(Component.literal("Advanced Gyroscope"));
        this.gyroPos     = pos;
        this.gyroMode    = gyroMode;
        this.baseStrength = baseStrength;
    }

    @Override
    protected void init() {
        gx = (width  - W) / 2;
        gy = (height - H) / 2;

        // ── Mode buttons ──────────────────────────────────────────────────────
        int modeY  = gy + 32;
        int modeW  = 120;
        int modeGap = 8;
        int modeStart = gx + (W - modeW * 2 - modeGap) / 2;

        for (int i = 0; i < MODE_NAMES.length; i++) {
            final int mode = i;
            addRenderableWidget(Button.builder(
                    Component.literal(MODE_NAMES[i]),
                    b -> { gyroMode = mode; rebuildWidgets(); })
                    .bounds(modeStart + i * (modeW + modeGap), modeY, modeW, 20).build());
        }

        // ── Strength: − / + ───────────────────────────────────────────────────
        int strengthY = gy + 82;
        addRenderableWidget(Button.builder(Component.literal("-"),
                b -> { baseStrength = Math.max(0.1f, baseStrength - 0.10f); })
                .bounds(gx + W / 2 - 36, strengthY, 16, 14).build());

        addRenderableWidget(Button.builder(Component.literal("+"),
                b -> { baseStrength = Math.min(1.0f, baseStrength + 0.10f); })
                .bounds(gx + W / 2 + 20, strengthY, 16, 14).build());

        // ── Save / Cancel ─────────────────────────────────────────────────────
        int btnY = gy + H - 26;
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            PacketDistributor.sendToServer(
                    new GyroConfigUpdatePacket(gyroPos, gyroMode, baseStrength));
            onClose();
        }).bounds(gx + 8, btnY, 120, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(gx + W - 128, btnY, 120, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);

        // Panel
        g.fill(gx, gy, gx + W, gy + H, COLOR_BG);
        g.fill(gx + 1, gy + 1, gx + W - 1, gy + H - 1, COLOR_BG_INNER);
        g.hLine(gx, gx + W - 1, gy,         COLOR_BORDER);
        g.hLine(gx, gx + W - 1, gy + H - 1, COLOR_BORDER);
        g.vLine(gx,         gy, gy + H - 1, COLOR_BORDER);
        g.vLine(gx + W - 1, gy, gy + H - 1, COLOR_BORDER);

        g.drawCenteredString(font, "Advanced Gyroscope", gx + W / 2, gy + 8,  COLOR_TITLE);
        g.hLine(gx + 4, gx + W - 5, gy + 21, 0xFF1A3870);
        g.drawCenteredString(font, "Mode", gx + W / 2, gy + 24, COLOR_LABEL);

        super.render(g, mx, my, pt);

        // Highlight active mode button
        int modeW  = 120;
        int modeGap = 8;
        int modeStart = gx + (W - modeW * 2 - modeGap) / 2;
        int hlX = modeStart + gyroMode * (modeW + modeGap);
        g.fill(hlX - 1, gy + 31, hlX + modeW + 1, gy + 53, COLOR_ACTIVE_HL);
        g.hLine(hlX - 1, hlX + modeW, gy + 31,  COLOR_TITLE);
        g.hLine(hlX - 1, hlX + modeW, gy + 52,  COLOR_TITLE);
        g.vLine(hlX - 1,     gy + 31, gy + 52,  COLOR_TITLE);
        g.vLine(hlX + modeW, gy + 31, gy + 52,  COLOR_TITLE);

        // Mode description
        g.drawCenteredString(font, MODE_DESC[gyroMode], gx + W / 2, gy + 57, COLOR_DESC);

        // Separator
        g.hLine(gx + 4, gx + W - 5, gy + 68, 0xFF1A3870);

        // Strength row
        int strengthY = gy + 72;
        g.drawCenteredString(font, "Correction Strength", gx + W / 2, strengthY, COLOR_LABEL);

        int pct = Math.round(baseStrength * 100);
        String valStr = pct + " %";
        int tw = font.width(valStr);
        g.fill(gx + W / 2 - tw / 2 - 3, gy + 83, gx + W / 2 + tw / 2 + 3, gy + 93, 0xFF000000);
        g.drawString(font, valStr, gx + W / 2 - tw / 2, gy + 84, COLOR_VALUE, true);

        g.drawCenteredString(font, "Redstone scales on top of this value",
                gx + W / 2, gy + 98, 0xFF2A5890);
    }

    @Override public boolean isPauseScreen() { return false; }
}
