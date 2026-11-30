package dev.friendmarks;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.Locale;
import java.util.function.DoubleConsumer;

public class ConfigScreen extends Screen {

    private final Screen parent;
    private final ClientConfig cfg = ClientConfig.get();
    private TextFieldWidget friendField;
    private TextFieldWidget publicField;

    public ConfigScreen(Screen parent) {
        super(Text.literal("Friend Marks — настройки"));
        this.parent = parent;
    }

    private Text toggleText() {
        return Text.literal("Луч: " + (cfg.pillarEnabled ? "ВКЛ" : "ВЫКЛ"));
    }

    private static int parseHex(String s, int fallback) {
        try {
            if (s.length() == 6) return Integer.parseInt(s, 16);
        } catch (NumberFormatException ignored) {
        }
        return fallback;
    }

    private TextFieldWidget hexField(int x, int y, int color) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, x, y, 80, 20, Text.empty());
        f.setMaxLength(6);
        f.setTextPredicate(s -> s.matches("[0-9a-fA-F]*"));
        f.setText(String.format("%06X", color & 0xFFFFFF));
        return f;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int y = height / 2 - 95;

        friendField = hexField(cx + 10, y, cfg.friendColor);
        addDrawableChild(friendField);
        y += 26;
        publicField = hexField(cx + 10, y, cfg.publicColor);
        addDrawableChild(publicField);
        y += 32;

        addDrawableChild(ButtonWidget.builder(toggleText(), b -> {
            cfg.pillarEnabled = !cfg.pillarEnabled;
            b.setMessage(toggleText());
        }).dimensions(cx - 100, y, 200, 20).build());
        y += 24;

        addDrawableChild(new Slider(cx - 100, y, 200, 20, "Высота луча", 16, 512, cfg.pillarHeight,
                v -> cfg.pillarHeight = Math.round(v)));
        y += 24;
        addDrawableChild(new Slider(cx - 100, y, 200, 20, "Толщина свечения", 0.1, 1.0, cfg.pillarWidth,
                v -> cfg.pillarWidth = Math.round(v * 100) / 100.0));
        y += 24;
        addDrawableChild(new Slider(cx - 100, y, 200, 20, "Яркость", 0.1, 1.0, cfg.pillarAlpha,
                v -> cfg.pillarAlpha = Math.round(v * 100) / 100.0));
        y += 32;

        addDrawableChild(ButtonWidget.builder(Text.literal("Друзья…"), b -> {
            applyAndSave();
            client.setScreen(new FriendsScreen(this));
        }).dimensions(cx - 100, y, 98, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> close())
                .dimensions(cx + 2, y, 98, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int cx = width / 2;
        int y0 = height / 2 - 95;

        ctx.drawCenteredTextWithShadow(textRenderer, title, cx, y0 - 26, 0xFFFFFFFF);
        ctx.drawTextWithShadow(textRenderer, "Цвет: для друзей", cx - 150, y0 + 6, 0xFFFFFFFF);
        ctx.drawTextWithShadow(textRenderer, "Цвет: для всех", cx - 150, y0 + 32, 0xFFFFFFFF);

        int fc = parseHex(friendField.getText(), cfg.friendColor);
        int pc = parseHex(publicField.getText(), cfg.publicColor);
        ctx.fill(cx + 98, y0 + 2, cx + 114, y0 + 18, 0xFF000000 | fc);
        ctx.fill(cx + 98, y0 + 28, cx + 114, y0 + 44, 0xFF000000 | pc);
    }

    private void applyAndSave() {
        cfg.friendColor = parseHex(friendField.getText(), cfg.friendColor);
        cfg.publicColor = parseHex(publicField.getText(), cfg.publicColor);
        cfg.save();
        cfg.sendToServer();
    }

    @Override
    public void close() {
        applyAndSave();
        client.setScreen(parent);
    }

    private static class Slider extends SliderWidget {
        private final String label;
        private final double min, max;
        private final DoubleConsumer onChange;

        Slider(int x, int y, int w, int h, String label, double min, double max, double value, DoubleConsumer onChange) {
            super(x, y, w, h, Text.empty(), (value - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        private double current() {
            return min + this.value * (max - min);
        }

        @Override
        protected void updateMessage() {
            if (label == null) return;
            setMessage(Text.literal(label + ": " + String.format(Locale.ROOT, "%.2f", current())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(current());
        }
    }
}
