package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.locomotion.LegKinematics;
import com.example.aeronautics_ik.network.LegConfigUpdatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/**
 * The leg settings screen shared by both leg controllers, in the Advanced Gyroscope's style (same panel, colours and
 * − value + steppers): leg length (Auto, 1–32 blocks), knees (1–16), width at the root and at the tip (Auto, 1–32
 * pixels), and the foot (None, Cube, Claw). Shift steps length and widths by 4. Hovering a row explains it.
 *
 * <p>Each controller has its own subclass ({@link BrainControllerScreen}, {@link HumanoidBrainControllerScreen}) for
 * its title, accent and where its look comes from; rows can be added for later settings (arms, stance).
 */
public abstract class LegControllerScreen extends Screen {

    protected static final int W = 280;
    protected static final int ROW_H = 24;
    protected static final int ROWS_TOP = 30;

    protected static final int COLOR_BG       = 0xFF060D22;
    protected static final int COLOR_BG_INNER = 0xFF0A1535;
    protected static final int COLOR_BORDER   = 0xFF1644A8;
    protected static final int COLOR_LABEL    = 0xFFDDDDFF;
    protected static final int COLOR_VALUE    = 0xFF66CCFF;
    protected static final int COLOR_DESC     = 0xFF3A7FCC;
    protected static final int COLOR_RULE     = 0xFF1A3870;

    /** A setting: its label, its value as shown, its help line, and how − and + change it. */
    protected record Row(String label, Supplier<String> value, Supplier<Component> help, Runnable down, Runnable up) {}

    private final BlockPos pos;
    protected final float currentLength;
    protected LegConfig config;
    private final List<Row> rows = new ArrayList<>();
    private int gx, gy, h;

    protected LegControllerScreen(Component title, BlockPos pos, LegConfig config, float currentLength) {
        super(title);
        this.pos = pos;
        this.config = config;
        this.currentLength = currentLength;
    }

    /** The accent for the title (each controller has its own). */
    protected abstract int titleColor();

    /** Where this controller's leg takes its look from, shown when no row is hovered. */
    protected abstract Component lookHint();

    /** The rows, top to bottom. Subclasses may add their own after these. */
    protected void addRows(List<Row> out) {
        out.add(new Row("gui.aeronautics_ik.leg_length",
                () -> config.length() == 0 ? Component.translatable("gui.aeronautics_ik.auto_value", String.format("%.1f", currentLength)).getString()
                        : Component.translatable("gui.aeronautics_ik.blocks", config.length()).getString(),
                () -> Component.translatable(config.length() == 0 ? "gui.aeronautics_ik.leg_length_auto_desc" : "gui.aeronautics_ik.leg_length_fixed_desc"),
                () -> config = config.withLength(repeat(v -> LegConfig.stepDown(v, LegConfig.MIN_LENGTH), config.length())),
                () -> config = config.withLength(repeat(v -> LegConfig.stepUp(v, LegConfig.MIN_LENGTH, LegConfig.MAX_LENGTH), config.length()))));
        out.add(new Row("gui.aeronautics_ik.knees", () -> Integer.toString(config.knees()),
                () -> Component.translatable("gui.aeronautics_ik.knees_desc"),
                () -> config = config.withKnees(config.knees() - 1),
                () -> config = config.withKnees(Math.min(LegKinematics.MAX_KNEES, config.knees() + 1))));
        out.add(new Row("gui.aeronautics_ik.width_root", () -> width(config.rootWidth()),
                () -> Component.translatable("gui.aeronautics_ik.width_root_desc"),
                () -> config = config.withRootWidth(repeat(v -> LegConfig.stepDown(v, LegConfig.MIN_WIDTH), config.rootWidth())),
                () -> config = config.withRootWidth(repeat(v -> LegConfig.stepUp(v, LegConfig.MIN_WIDTH, LegConfig.MAX_WIDTH), config.rootWidth()))));
        out.add(new Row("gui.aeronautics_ik.width_tip", () -> width(config.tipWidth()),
                () -> Component.translatable("gui.aeronautics_ik.width_tip_desc"),
                () -> config = config.withTipWidth(repeat(v -> LegConfig.stepDown(v, LegConfig.MIN_WIDTH), config.tipWidth())),
                () -> config = config.withTipWidth(repeat(v -> LegConfig.stepUp(v, LegConfig.MIN_WIDTH, LegConfig.MAX_WIDTH), config.tipWidth()))));
        out.add(new Row("gui.aeronautics_ik.foot", () -> Component.translatable(config.foot().key()).getString(),
                () -> Component.translatable("gui.aeronautics_ik.foot_desc"),
                () -> config = config.withFoot(config.foot().previous()),
                () -> config = config.withFoot(config.foot().next())));
    }

    private static String width(int px) {
        return px == 0 ? Component.translatable("gui.aeronautics_ik.leg_length_auto").getString()
                : Component.translatable("gui.aeronautics_ik.pixels", px).getString();
    }

    /** One step, or four with Shift held. */
    private static int repeat(IntUnaryOperator step, int value) {
        int times = hasShiftDown() ? 4 : 1;
        for (int i = 0; i < times; i++) value = step.applyAsInt(value);
        return value;
    }

    @Override
    protected void init() {
        rows.clear();
        addRows(rows);
        h = ROWS_TOP + rows.size() * ROW_H + 78;   // room for a four-line help text
        gx = (width - W) / 2;
        gy = (height - h) / 2;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = gy + ROWS_TOP + i * ROW_H + 2;
            addRenderableWidget(Button.builder(Component.literal("-"), b -> row.down().run()).bounds(gx + W - 114, y, 16, 14).build());
            addRenderableWidget(Button.builder(Component.literal("+"), b -> row.up().run()).bounds(gx + W - 34, y, 16, 14).build());
        }
        int btnY = gy + h - 26;
        addRenderableWidget(Button.builder(Component.translatable("gui.aeronautics_ik.save"), b -> {
            PacketDistributor.sendToServer(new LegConfigUpdatePacket(pos, config));
            onClose();
        }).bounds(gx + 8, btnY, 120, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(gx + W - 128, btnY, 120, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        g.fill(gx, gy, gx + W, gy + h, COLOR_BG);
        g.fill(gx + 1, gy + 1, gx + W - 1, gy + h - 1, COLOR_BG_INNER);
        g.hLine(gx, gx + W - 1, gy, COLOR_BORDER);
        g.hLine(gx, gx + W - 1, gy + h - 1, COLOR_BORDER);
        g.vLine(gx, gy, gy + h - 1, COLOR_BORDER);
        g.vLine(gx + W - 1, gy, gy + h - 1, COLOR_BORDER);

        g.drawCenteredString(font, title, gx + W / 2, gy + 8, titleColor());
        g.hLine(gx + 4, gx + W - 5, gy + 21, COLOR_RULE);

        Component help = lookHint();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int top = gy + ROWS_TOP + i * ROW_H;
            boolean hover = mx >= gx + 4 && mx < gx + W - 4 && my >= top && my < top + ROW_H;
            if (hover) {
                g.fill(gx + 4, top - 1, gx + W - 4, top + ROW_H - 3, 0xFF0E1D48);
                help = row.help().get();
            }
            g.drawString(font, Component.translatable(row.label()), gx + 14, top + 5, COLOR_LABEL);
            g.fill(gx + W - 96, top + 2, gx + W - 36, top + 16, 0xFF000000);
            g.drawCenteredString(font, row.value().get(), gx + W - 66, top + 5, COLOR_VALUE);
        }
        int helpY = gy + ROWS_TOP + rows.size() * ROW_H + 4;
        g.hLine(gx + 4, gx + W - 5, helpY - 4, COLOR_RULE);
        g.drawWordWrap(font, help, gx + 12, helpY + 2, W - 24, COLOR_DESC);

        super.render(g, mx, my, pt);
    }

    @Override public boolean isPauseScreen() { return false; }
}
