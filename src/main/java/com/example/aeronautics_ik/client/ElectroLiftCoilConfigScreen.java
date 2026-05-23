package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.network.ElectroCoilConfigUpdatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Config screen for Electro Lift Coil.
 *
 * Force mode is always LOCAL (identical to aeronautics:andesite_propeller):
 *   thrust direction = block facing in ship's LOCAL frame,
 *   applied at block plot position (creates torque when off-centre).
 *
 * Only configurable parameter: Base Push (peak thrust at redstone signal 15).
 * Thrust = BasePush × (signal / 15) × timeStep  per Rapier integration step.
 */
public class ElectroLiftCoilConfigScreen extends Screen {

    private static final int W    = 260;
    private static final int H    = 140;
    private static final int ROWH = 24;
    private static final int COL_LABEL = 8;
    private static final int COL_MINUS = 155;
    private static final int COL_VAL   = 182;
    private static final int COL_PLUS  = 194;

    private final BlockPos coilPos;
    private float basePush;
    private int gx, gy;

    public ElectroLiftCoilConfigScreen(BlockPos pos, float basePush) {
        super(Component.literal("Electro Lift Coil"));
        this.coilPos  = pos;
        this.basePush = basePush;
    }

    @Override
    protected void init() {
        gx = (width  - W) / 2;
        gy = (height - H) / 2;
        int y0 = gy + 32;

        addPM(y0, 10f, () -> (double) basePush,
                v -> basePush = (float) clamp(v, 10, 500));

        int btnY = gy + H - 28;
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            PacketDistributor.sendToServer(new ElectroCoilConfigUpdatePacket(coilPos, basePush));
            onClose();
        }).bounds(gx + 8, btnY, 110, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"),
                b -> onClose())
                .bounds(gx + W - 118, btnY, 110, 20).build());
    }

    private void addPM(int y, double step,
                        java.util.function.Supplier<Double> get,
                        java.util.function.Consumer<Double> set) {
        addRenderableWidget(Button.builder(Component.literal("-"),
                b -> set.accept(round(get.get() - step, step)))
                .bounds(gx + COL_MINUS, y + 5, 16, 14).build());
        addRenderableWidget(Button.builder(Component.literal("+"),
                b -> set.accept(round(get.get() + step, step)))
                .bounds(gx + COL_PLUS, y + 5, 16, 14).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        g.fill(gx, gy, gx + W, gy + H, 0xFF060D22);
        g.fill(gx+1, gy+1, gx+W-1, gy+H-1, 0xFF0A1535);

        int border = 0xFF1644A8;
        g.hLine(gx, gx+W-1, gy,     border);
        g.hLine(gx, gx+W-1, gy+H-1, border);
        g.vLine(gx,       gy, gy+H-1, border);
        g.vLine(gx+W-1,   gy, gy+H-1, border);

        g.drawCenteredString(font, "Electro Lift Coil", gx+W/2, gy+8, 0xFF5AB4FF);
        g.hLine(gx+4, gx+W-5, gy+21, 0xFF1A3870);

        drawLabel(g, gy + 32, "Peak Thrust (N)  [max 500]");

        super.render(g, mx, my, pt);

        drawValue(g, gy + 32, basePush);

        g.drawCenteredString(font, "LOCAL mode  (rotates with ship, like Aeronautics propeller)",
                gx+W/2, gy+H-46, 0xFF3A7FCC);
        g.drawCenteredString(font, "Thrust = BasePush x (redstone / 15)  |  Signal 15 = full thrust",
                gx+W/2, gy+H-35, 0xFF2A5890);
    }

    private void drawLabel(GuiGraphics g, int rowY, String text) {
        g.drawString(font, text, gx+COL_LABEL, rowY+8, 0xFFDDDDFF, true);
    }

    private void drawValue(GuiGraphics g, int rowY, double value) {
        String txt = String.valueOf((int) value);
        int tw = font.width(txt);
        int cx = gx + COL_VAL;
        g.fill(cx - tw/2 - 2, rowY+6, cx + tw/2 + 2, rowY+16, 0xFF000000);
        g.drawString(font, txt, cx - tw/2, rowY+7, 0xFF66CCFF, true);
    }

    @Override public boolean isPauseScreen() { return false; }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
    private static double round(double v, double step) {
        return Math.round(v / step) * step;
    }
}
