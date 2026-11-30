package dev.friendmarks;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Добавить / убрать друга без команд. Под капотом отправляет /friend add|remove|list. */
public class FriendsScreen extends Screen {

    private final Screen parent;
    private TextFieldWidget nameField;

    public FriendsScreen(Screen parent) {
        super(Text.literal("Друзья"));
        this.parent = parent;
    }

    private void run(String command) {
        if (client != null && client.player != null) {
            client.player.networkHandler.sendChatCommand(command);
        }
        client.setScreen(null); // закрываем, чтобы был виден ответ в чате
    }

    private void runWithName(String prefix) {
        String name = nameField.getText().trim();
        if (!name.isEmpty()) run(prefix + name);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int y = height / 2 - 45;

        nameField = new TextFieldWidget(textRenderer, cx - 100, y, 200, 20, Text.empty());
        nameField.setMaxLength(16);
        nameField.setPlaceholder(Text.literal("Ник игрока"));
        nameField.setTextPredicate(s -> s.matches("[A-Za-z0-9_]*"));
        addDrawableChild(nameField);
        setInitialFocus(nameField);
        y += 28;

        addDrawableChild(ButtonWidget.builder(Text.literal("Добавить в друзья"), b -> runWithName("friend add "))
                .dimensions(cx - 100, y, 200, 20).build());
        y += 24;
        addDrawableChild(ButtonWidget.builder(Text.literal("Убрать из друзей"), b -> runWithName("friend remove "))
                .dimensions(cx - 100, y, 200, 20).build());
        y += 24;
        addDrawableChild(ButtonWidget.builder(Text.literal("Показать список друзей"), b -> run("friend list"))
                .dimensions(cx - 100, y, 200, 20).build());
        y += 32;
        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"), b -> close())
                .dimensions(cx - 100, y, 200, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int cx = width / 2;
        ctx.drawCenteredTextWithShadow(textRenderer, title, cx, height / 2 - 78, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "Друг тоже должен добавить тебя в ответ", cx, height / 2 - 62, 0xFFAAAAAA);
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }
}
