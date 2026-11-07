package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.locomotion.LegKinematics;
import com.example.aeronautics_ik.network.LegConfigUpdatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The leg settings screen shared by both leg controllers, in the Advanced Gyroscope's style: sliders for leg length
 * (Auto, 1-64 blocks), knees (1-16), width at the root and the tip (Auto, 1-64 pixels) and Leg Power (0.25x-10x),
 * a stepper for the foot (None, Cube, Claw), and a live Load panel: how much of the ship this leg carries, the power
 * that takes, and whether it's enough. Hovering a row explains it; sliders also take the arrow keys.
 *
 * <p>Each controller has its own subclass ({@link BrainControllerScreen}, {@link HumanoidBrainControllerScreen}) for
 * its title, accent and where its look comes from; rows can be added for later settings.
 */
public abstract class LegControllerScreen extends Screen {

    protected static final int W = 320;
    protected static final int ROW_H = 24;
    protected static final int ROWS_TOP = 30;
    private static final int LOAD_H = 46;

    protected static final int COLOR_BG       = 0xFF060D22;
    protected static final int COLOR_BG_INNER = 0xFF0A1535;
    protected static final int COLOR_BORDER   = 0xFF1644A8;
    protected static final int COLOR_LABEL    = 0xFFDDDDFF;
    protected static final int COLOR_VALUE    = 0xFF66CCFF;
    protected static final int COLOR_DESC     = 0xFF3A7FCC;
    protected static final int COLOR_RULE     = 0xFF1A3870;
    private static final int COLOR_OK = 0xFF66DD88, COLOR_NEAR = 0xFFE6C34A, COLOR_OVER = 0xFFFF6A5A;

    /** A setting: its label and help, and either a slider (int range) or a stepper (down / up). */
    protected record Row(String label, Supplier<Component> help, int min, int max, IntSupplier get, IntConsumer set,
                         IntFunction<String> format, Runnable down, Runnable up) {
        static Row slider(String label, Supplier<Component> help, int min, int max, IntSupplier get, IntConsumer set, IntFunction<String> format) {
            return new Row(label, help, min, max, get, set, format, null, null);
        }

        static Row stepper(String label, Supplier<Component> help, Supplier<String> value, Runnable down, Runnable up) {
            return new Row(label, help, 0, 0, () -> 0, v -> {}, v -> value.get(), down, up);
        }

        boolean isSlider() { return down == null; }
    }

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
        out.add(Row.slider("gui.aeronautics_ik.leg_length",
                () -> Component.translatable(config.length() == 0 ? "gui.aeronautics_ik.leg_length_auto_desc" : "gui.aeronautics_ik.leg_length_fixed_desc"),
                0, LegConfig.MAX_LENGTH, config::length, v -> config = config.withLength(v),
                v -> v == 0 ? Component.translatable("gui.aeronautics_ik.auto_value", String.format(Locale.ROOT, "%.1f", currentLength)).getString()
                        : Component.translatable("gui.aeronautics_ik.blocks", v).getString()));
        out.add(Row.slider("gui.aeronautics_ik.knees", () -> Component.translatable("gui.aeronautics_ik.knees_desc"),
                1, LegKinematics.MAX_KNEES, config::knees, v -> config = config.withKnees(v), Integer::toString));
        out.add(Row.slider("gui.aeronautics_ik.width_root", () -> Component.translatable("gui.aeronautics_ik.width_root_desc"),
                0, LegConfig.MAX_WIDTH, config::rootWidth, v -> config = config.withRootWidth(v), LegControllerScreen::width));
        out.add(Row.slider("gui.aeronautics_ik.width_tip", () -> Component.translatable("gui.aeronautics_ik.width_tip_desc"),
                0, LegConfig.MAX_WIDTH, config::tipWidth, v -> config = config.withTipWidth(v), LegControllerScreen::width));
        out.add(Row.slider("gui.aeronautics_ik.power", () -> Component.translatable("gui.aeronautics_ik.power_desc"),
                LegConfig.MIN_POWER, LegConfig.MAX_POWER, config::power, v -> config = config.withPower(v),
                v -> String.format(Locale.ROOT, "%.2fx", v / 4.0)));
        out.add(Row.stepper("gui.aeronautics_ik.foot", () -> Component.translatable("gui.aeronautics_ik.foot_desc"),
                () -> Component.translatable(config.foot().key()).getString(),
                () -> config = config.withFoot(config.foot().previous()),
                () -> config = config.withFoot(config.foot().next())));
    }

    private static String width(int px) {
        return px == 0 ? Component.translatable("gui.aeronautics_ik.leg_length_auto").getString()
                : Component.translatable("gui.aeronautics_ik.pixels", px).getString();
    }

    @Override
    protected void init() {
        rows.clear();
        addRows(rows);
        h = ROWS_TOP + rows.size() * ROW_H + LOAD_H + 88;
        gx = (width - W) / 2;
        gy = (height - h) / 2;
        int controlX = gx + W - 184, controlW = 170;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = gy + ROWS_TOP + i * ROW_H + 1;
            if (row.isSlider()) {
                addRenderableWidget(new ValueSlider(controlX, y, controlW, 18, row));
            } else {
                addRenderableWidget(Button.builder(Component.literal("-"), b -> row.down().run()).bounds(controlX, y, 18, 18).build());
                addRenderableWidget(Button.builder(Component.literal("+"), b -> row.up().run()).bounds(controlX + controlW - 18, y, 18, 18).build());
            }
        }
        int btnY = gy + h - 26;
        addRenderableWidget(Button.builder(Component.translatable("gui.aeronautics_ik.apply_all"), b -> {
            PacketDistributor.sendToServer(new LegConfigUpdatePacket(pos, config, true));
            onClose();
        }).bounds(gx + 8, btnY - 24, W - 16, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.aeronautics_ik.save"), b -> {
            PacketDistributor.sendToServer(new LegConfigUpdatePacket(pos, config, false));
            onClose();
        }).bounds(gx + 8, btnY, 140, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(gx + W - 148, btnY, 140, 20).build());
    }

    /** A slider over a row's whole integer range, snapping to whole steps, showing the row's formatted value. */
    private static final class ValueSlider extends AbstractSliderButton {
        private final Row row;

        ValueSlider(int x, int y, int w, int h, Row row) {
            super(x, y, w, h, Component.empty(), fraction(row, row.get().getAsInt()));
            this.row = row;
            updateMessage();
        }

        private static double fraction(Row row, int v) {
            return row.max() == row.min() ? 0 : (double) (v - row.min()) / (row.max() - row.min());
        }

        private int current() {
            return row.min() + (int) Math.round(Mth.clamp(value, 0, 1) * (row.max() - row.min()));
        }

        @Override protected void updateMessage() {
            setMessage(Component.literal(row.format().apply(current())));
        }

        @Override protected void applyValue() {
            int v = current();
            row.set().accept(v);
            value = fraction(row, v);   // snap the handle to the step
        }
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
            boolean hover = mx >= gx + 4 && mx < gx + W - 4 && my >= top && my < top + ROW_H - 2;
            if (hover) {
                g.fill(gx + 4, top - 2, gx + W - 4, top + ROW_H - 3, 0xFF0E1D48);
                help = row.help().get();
            }
            g.drawString(font, Component.translatable(row.label()), gx + 14, top + 6, COLOR_LABEL);
            if (!row.isSlider()) {
                int cx = gx + W - 184 + 85;
                g.fill(cx - 64, top + 1, cx + 64, top + 19, 0xFF000000);
                g.drawCenteredString(font, row.format().apply(0), cx, top + 6, COLOR_VALUE);
            }
        }

        int loadTop = gy + ROWS_TOP + rows.size() * ROW_H + 2;
        g.hLine(gx + 4, gx + W - 5, loadTop - 2, COLOR_RULE);
        renderLoad(g, loadTop);

        int helpY = loadTop + LOAD_H;
        g.hLine(gx + 4, gx + W - 5, helpY - 3, COLOR_RULE);
        g.drawWordWrap(font, help, gx + 12, helpY + 1, W - 24, COLOR_DESC);

        super.render(g, mx, my, pt);
    }

    /** The Load panel: what this leg carries now, the power that takes, and whether its power is enough. */
    private void renderLoad(GuiGraphics g, int top) {
        g.drawString(font, Component.translatable("gui.aeronautics_ik.load"), gx + 14, top + 3, COLOR_LABEL);
        ClientLegs.LegView v = ClientLegs.leg(pos);
        if (v == null || v.shipMass() <= 0) {
            g.drawString(font, Component.translatable("gui.aeronautics_ik.load_none"), gx + 14, top + 16, COLOR_DESC);
            return;
        }
        double power = config.powerFactor();
        double required = v.requiredPower();
        g.drawString(font, Component.translatable("gui.aeronautics_ik.load_line",
                String.format(Locale.ROOT, "%.0f%%", v.loadShare() * 100), mass(v.shipMass()),
                String.format(Locale.ROOT, "%.2fx", required), String.format(Locale.ROOT, "%.2fx", power)), gx + 14, top + 16, COLOR_VALUE);
        int color;
        Component status;
        if (required <= power * 0.9) {
            color = COLOR_OK;
            status = Component.translatable("gui.aeronautics_ik.load_ok", String.format(Locale.ROOT, "%.0f%%", 100 * required / power));
        } else if (required <= power) {
            color = COLOR_NEAR;
            status = Component.translatable("gui.aeronautics_ik.load_near", String.format(Locale.ROOT, "%.0f%%", 100 * required / power));
        } else {
            color = COLOR_OVER;
            double suggest = Math.min(LegConfig.MAX_POWER / 4.0, Math.ceil(required * 1.2 * 4) / 4.0);
            status = Component.translatable("gui.aeronautics_ik.load_over", String.format(Locale.ROOT, "%.2fx", suggest));
        }
        g.drawString(font, status, gx + 14, top + 28, color);
    }

    private static String mass(float m) {
        return m >= 10000 ? String.format(Locale.ROOT, "%.1fk", m / 1000) : String.format(Locale.ROOT, "%.0f", m);
    }

    @Override public boolean isPauseScreen() { return false; }
}
