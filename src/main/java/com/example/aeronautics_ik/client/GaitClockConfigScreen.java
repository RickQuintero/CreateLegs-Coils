package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.blockentity.GaitClockBlockEntity;
import com.example.aeronautics_ik.network.GaitClockConfigUpdatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Config screen for the Gait Controller.
 *
 * Layout:
 *   ┌─────────────────────────────────────┐
 *   │          Gait Controller            │
 *   │  Active Phases:  [−]  2  [+]        │
 *   │ ───────────────────────────────── │
 *   │  NORTH  [ON ]  [−] 10 [+] ticks    │
 *   │  SOUTH  [ON ]  [−] 10 [+] ticks    │
 *   │  EAST   [OFF]  [−] 10 [+] ticks    │
 *   │  …                                  │
 *   │         [ Save ]   [ Cancel ]       │
 *   └─────────────────────────────────────┘
 *
 * Only the first phaseCount rows are shown and interactive.
 */
public class GaitClockConfigScreen extends Screen {

    private static final int W    = 290;
    private static final int ROWH = 24;

    // Column layout
    private static final int COL_LABEL  =   8;
    private static final int COL_TOGGLE = 68;
    private static final int COL_MINUS  = 148;
    private static final int COL_VAL    = 172;
    private static final int COL_PLUS   = 184;

    private static final String[] FACE_NAMES = {"North", "South", "East", "West", "Up", "Down"};

    private final BlockPos clockPos;
    private int       phaseCount;
    private int[]     phaseTicks;
    private boolean[] phaseEnabled;
    private int gx, gy;

    // Keep refs so we can show/hide them when phaseCount changes
    private final Button[] toggleBtns = new Button[6];
    private final Button[] minusBtns  = new Button[6];
    private final Button[] plusBtns   = new Button[6];

    public GaitClockConfigScreen(BlockPos pos, int phaseCount,
                                  int[] phaseTicks, boolean[] phaseEnabled) {
        super(Component.literal("Gait Controller"));
        this.clockPos     = pos;
        this.phaseCount   = phaseCount;
        this.phaseTicks   = phaseTicks.clone();
        this.phaseEnabled = phaseEnabled.clone();
    }

    private int windowH() {
        // header(32) + phaseCount row(24) + separator(8) + 6 phase rows(24 each) + buttons(40)
        return 32 + 24 + 8 + 6 * ROWH + 40;
    }

    @Override
    protected void init() {
        int H = windowH();
        gx = (width  - W) / 2;
        gy = (height - H) / 2;

        int y0 = gy + 32;

        // ── Phase count row ───────────────────────────────────────────────────
        addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            phaseCount = Math.max(2, phaseCount - 1);
            refreshRowVisibility();
        }).bounds(gx + COL_MINUS, y0 + 5, 16, 14).build());

        addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            phaseCount = Math.min(6, phaseCount + 1);
            refreshRowVisibility();
        }).bounds(gx + COL_PLUS, y0 + 5, 16, 14).build());

        int rowBase = y0 + 24 + 8; // below separator

        // ── Per-face rows ─────────────────────────────────────────────────────
        for (int i = 0; i < 6; i++) {
            final int fi = i;

            toggleBtns[i] = Button.builder(
                    Component.literal(phaseEnabled[fi] ? "[ON ]" : "[OFF]"),
                    b -> {
                        phaseEnabled[fi] = !phaseEnabled[fi];
                        b.setMessage(Component.literal(phaseEnabled[fi] ? "[ON ]" : "[OFF]"));
                    })
                    .bounds(gx + COL_TOGGLE, rowBase + fi * ROWH + 5, 42, 14)
                    .build();

            minusBtns[i] = Button.builder(Component.literal("-"), b ->
                    phaseTicks[fi] = Math.max(1, phaseTicks[fi] - 1))
                    .bounds(gx + COL_MINUS, rowBase + fi * ROWH + 5, 16, 14)
                    .build();

            plusBtns[i] = Button.builder(Component.literal("+"), b ->
                    phaseTicks[fi] = Math.min(200, phaseTicks[fi] + 1))
                    .bounds(gx + COL_PLUS, rowBase + fi * ROWH + 5, 16, 14)
                    .build();

            addRenderableWidget(toggleBtns[i]);
            addRenderableWidget(minusBtns[i]);
            addRenderableWidget(plusBtns[i]);
        }

        refreshRowVisibility();

        // ── Save / Cancel ─────────────────────────────────────────────────────
        int H2 = windowH();
        int btnY = gy + H2 - 30;

        addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            PacketDistributor.sendToServer(new GaitClockConfigUpdatePacket(
                    clockPos, phaseCount, phaseTicks, phaseEnabled));
            onClose();
        }).bounds(gx + 8, btnY, 120, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"),
                b -> onClose())
                .bounds(gx + W - 128, btnY, 120, 20).build());
    }

    /** Enables/disables per-face row widgets based on current phaseCount. */
    private void refreshRowVisibility() {
        for (int i = 0; i < 6; i++) {
            boolean active = i < phaseCount;
            if (toggleBtns[i] != null) toggleBtns[i].active = active;
            if (minusBtns[i]  != null) minusBtns[i].active  = active;
            if (plusBtns[i]   != null) plusBtns[i].active   = active;
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        int H = windowH();
        renderBackground(g, mx, my, pt);

        // Window chrome
        g.fill(gx, gy, gx + W, gy + H, 0xFF0D160D);
        g.fill(gx + 1, gy + 1, gx + W - 1, gy + H - 1, 0xFF162016);
        int border = 0xFF2A7A2A;
        g.hLine(gx, gx + W - 1, gy,         border);
        g.hLine(gx, gx + W - 1, gy + H - 1, border);
        g.vLine(gx,          gy, gy + H - 1, border);
        g.vLine(gx + W - 1,  gy, gy + H - 1, border);

        g.drawCenteredString(font, "Gait Controller", gx + W / 2, gy + 8, 0xFF88FF88);
        g.hLine(gx + 4, gx + W - 5, gy + 21, 0xFF204820);

        int y0 = gy + 32;

        // Phase count row
        g.drawString(font, "Active Phases:", gx + COL_LABEL, y0 + 8, 0xFFDDDDDD, false);
        g.drawCenteredString(font, String.valueOf(phaseCount), gx + COL_VAL, y0 + 8, 0xFF88FF88);

        // Separator
        int sepY = y0 + 24 + 4;
        g.hLine(gx + 4, gx + W - 5, sepY, 0xFF204820);

        int rowBase = y0 + 24 + 8;

        // Per-face rows
        for (int i = 0; i < 6; i++) {
            boolean active = i < phaseCount;
            int rowY = rowBase + i * ROWH;
            int labelColor = active ? 0xFFDDDDDD : 0xFF555555;

            // Face direction label — shows the phase number for easy wiring reference
            String label = "Ph" + (i + 1) + " " + FACE_NAMES[i];
            g.drawString(font, label, gx + COL_LABEL, rowY + 8, labelColor, false);

            if (active) {
                // Tick count value
                g.drawCenteredString(font, String.valueOf(phaseTicks[i]),
                        gx + COL_VAL, rowY + 8, 0xFFFFFF44);
                g.drawString(font, "ticks", gx + COL_PLUS + 20, rowY + 8, 0xFF888888, false);
            }
        }

        super.render(g, mx, my, pt);

        g.drawCenteredString(font, "Each face outputs redstone 15 while its phase is active",
                gx + W / 2, gy + H - 12, 0xFF336633);
    }

    @Override public boolean isPauseScreen() { return false; }
}
