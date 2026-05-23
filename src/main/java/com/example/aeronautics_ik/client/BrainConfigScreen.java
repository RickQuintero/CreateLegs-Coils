package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.network.BrainConfigUpdatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public class BrainConfigScreen extends Screen {

    private static final int W    = 270;
    private static final int H    = 252;
    private static final int ROWH = 24;

    private static final int COL_LABEL = 8;
    private static final int COL_MINUS = 155;
    private static final int COL_VAL   = 182;
    private static final int COL_PLUS  = 194;

    private final BlockPos brainPos;
    private double stepRange, stepHeight, footX, footY, footZ;
    private int     globalSpeed;
    private boolean visualize;
    private boolean motorFlip;
    private int gx, gy;

    public BrainConfigScreen(BlockPos pos,
                              double stepRange, double stepHeight,
                              double footX, double footY, double footZ,
                              int globalSpeed, boolean visualize,
                              boolean motorFlip,
                              @SuppressWarnings("unused") boolean redstoneStep) {
        super(Component.literal("Brain Controller"));
        this.brainPos    = pos;
        this.stepRange   = stepRange;   this.stepHeight = stepHeight;
        this.footX = footX; this.footY = footY; this.footZ = footZ;
        this.globalSpeed = globalSpeed;
        this.visualize   = visualize;
        this.motorFlip   = motorFlip;
    }

    @Override
    protected void init() {
        gx = (width  - W) / 2;
        gy = (height - H) / 2;
        int y0 = gy + 32;

        addPM(y0,          1,   () -> (double) globalSpeed, v -> globalSpeed = (int) clamp(v, 0, 15));
        addPM(y0 + ROWH,   0.5, () -> stepRange,  v -> stepRange  = clamp(v, 0.5, 15.0));
        addPM(y0 + ROWH*2, 0.1, () -> stepHeight, v -> stepHeight = clamp(v, 0.0,  5.0));
        addPM(y0 + ROWH*3, 0.5, () -> footX, v -> footX = clamp(v, -15, 15));
        addPM(y0 + ROWH*4, 0.5, () -> footY, v -> footY = clamp(v, -15, 15));
        addPM(y0 + ROWH*5, 0.5, () -> footZ, v -> footZ = clamp(v, -15, 15));

        int vizY = y0 + ROWH * 6 + 4;
        addRenderableWidget(Button.builder(
                Component.literal(visualize ? "[ON]  Visualization" : "[OFF] Visualization"),
                b -> {
                    visualize = !visualize;
                    b.setMessage(Component.literal(visualize ? "[ON]  Visualization" : "[OFF] Visualization"));
                })
                .bounds(gx + COL_LABEL, vizY, 170, 18).build());

        int flipY = vizY + 22;
        addRenderableWidget(Button.builder(
                Component.literal(motorFlip ? "[ON]  Motor Flip" : "[OFF] Motor Flip"),
                b -> {
                    motorFlip = !motorFlip;
                    b.setMessage(Component.literal(motorFlip ? "[ON]  Motor Flip" : "[OFF] Motor Flip"));
                })
                .bounds(gx + COL_LABEL, flipY, 130, 18).build());

        int btnY = gy + H - 28;
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            PacketDistributor.sendToServer(new BrainConfigUpdatePacket(
                    brainPos, stepRange, stepHeight, footX, footY, footZ,
                    globalSpeed, visualize, motorFlip, false)); // stepMode always AUTO
            onClose();
        }).bounds(gx + 8, btnY, 120, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"),
                b -> onClose())
                .bounds(gx + W - 128, btnY, 120, 20).build());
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
        g.fill(gx, gy, gx + W, gy + H, 0xFF1C1208);
        g.fill(gx + 1, gy + 1, gx + W - 1, gy + H - 1, 0xFF2A1E10);

        int border = 0xFF5E4A28;
        g.hLine(gx, gx + W - 1, gy,         border);
        g.hLine(gx, gx + W - 1, gy + H - 1, border);
        g.vLine(gx,          gy, gy + H - 1, border);
        g.vLine(gx + W - 1,  gy, gy + H - 1, border);

        g.drawCenteredString(font, "Brain Controller", gx + W / 2, gy + 8, 0xFFE8C060);
        g.hLine(gx + 4, gx + W - 5, gy + 21, 0xFF3A2C14);

        int y0 = gy + 32;
        drawLabel(g, y0,          "Speed  (0=off)");
        drawLabel(g, y0 + ROWH,   "Step Range");
        drawLabel(g, y0 + ROWH*2, "Step Height");
        drawLabel(g, y0 + ROWH*3, "Foot Offset X");
        drawLabel(g, y0 + ROWH*4, "Foot Offset Y");
        drawLabel(g, y0 + ROWH*5, "Foot Offset Z");

        super.render(g, mx, my, pt);

        drawValue(g, y0,          globalSpeed, false);
        drawValue(g, y0 + ROWH,   stepRange,   true);
        drawValue(g, y0 + ROWH*2, stepHeight,  true);
        drawValue(g, y0 + ROWH*3, footX,       true);
        drawValue(g, y0 + ROWH*4, footY,       true);
        drawValue(g, y0 + ROWH*5, footZ,       true);

        g.drawCenteredString(font, "Foot Offset: body-local  |  Stepping: controlled by Gait Clock",
                gx + W / 2, gy + H - 10, 0xFF556655);
    }

    private void drawLabel(GuiGraphics g, int rowY, String text) {
        g.drawString(font, text, gx + COL_LABEL, rowY + 8, 0xFFDDDDDD, true);
    }

    private void drawValue(GuiGraphics g, int rowY, double value, boolean decimal) {
        String txt = decimal ? String.format("%.2f", value) : String.valueOf((int) value);
        int tw = font.width(txt);
        int cx = gx + COL_VAL;
        g.fill(cx - tw / 2 - 2, rowY + 6, cx + tw / 2 + 2, rowY + 16, 0xFF000000);
        g.drawString(font, txt, cx - tw / 2, rowY + 7, 0xFFFFFF44, true);
    }

    @Override public boolean isPauseScreen() { return false; }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
    private static double round(double v, double step) {
        return Math.round(v / step) * step;
    }
}
