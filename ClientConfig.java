package dev.friendmarks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;

/** Настройки игрока: config/friendmarks-client.json. Меняются кнопкой K в игре. */
public class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ClientConfig instance;

    // Цвета (RRGGBB) твоих меток — их увидят и друзья/остальные
    public int friendColor = 0x1E9BFF;
    public int publicColor = 0xFFFF55;

    // Столб света (виден только тебе, это настройка отображения)
    public boolean pillarEnabled = true;
    public double pillarHeight = 256;   // блоков
    public double pillarWidth = 0.6;    // толщина в блоках
    public double pillarAlpha = 0.8;    // прозрачность у основания

    public static ClientConfig get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("friendmarks-client.json");
    }

    private static ClientConfig load() {
        Path p = path();
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p)) {
                ClientConfig c = GSON.fromJson(r, ClientConfig.class);
                if (c != null) return c;
            } catch (Exception e) {
                System.err.println("[FriendMarks] Не удалось прочитать конфиг: " + e);
            }
        }
        return new ClientConfig();
    }

    public void save() {
        try {
            Files.writeString(path(), GSON.toJson(this));
        } catch (Exception e) {
            System.err.println("[FriendMarks] Не удалось сохранить конфиг: " + e);
        }
    }

    /** Сообщает серверу, какими цветами рисовать мои метки. */
    public void sendToServer() {
        try {
            if (!ClientPlayNetworking.canSend(SettingsPayload.ID)) {
                return; // мода нет на сервере — тихо выходим
            }
            ClientPlayNetworking.send(new SettingsPayload(friendColor & 0xFFFFFF, publicColor & 0xFFFFFF));
        } catch (Exception e) {
            System.err.println("[FriendMarks] Не удалось отправить Settings: " + e.getMessage());
        }
    }
}
