package dev.friendmarks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.CommandSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class FriendMarks implements ModInitializer {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_MARKERS = 50;
    private static final int DEFAULT_FRIEND = 0xFF1E9BFF;
    private static final int DEFAULT_PUBLIC = 0xFFFFFF55;

    // ---- данные, которые хранятся в файле мира: <мир>/friendmarks.json ----
    public static class Stored {
        public String name;
        public String dimension;
        public int x, y, z;
        public boolean isPublic;
        public int color; // ARGB; 0 = не задан (старые метки)
    }

    public static class Data {
        public Map<String, List<Stored>> markers = new HashMap<>();   // uuid владельца -> метки
        public Map<String, Set<String>> friends = new HashMap<>();    // uuid -> кого он добавил
        public Map<String, String> names = new HashMap<>();           // uuid -> ник
    }

    static Data data = new Data();
    static Path file;
    /** Цвета, выбранные игроками в настройках (только пока игрок онлайн). [0] = для друзей, [1] = для всех. */
    static final Map<UUID, int[]> settings = new HashMap<>();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(MarkersPayload.ID, MarkersPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(MarkerDeltaPayload.ID, MarkerDeltaPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PlaceMarkerPayload.ID, PlaceMarkerPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SettingsPayload.ID, SettingsPayload.CODEC);

        // Клиент нажал кнопку: ставим метку туда, куда он указал курсором.
        ServerPlayNetworking.registerGlobalReceiver(PlaceMarkerPayload.ID, (payload, context) -> {
            try {
                ServerPlayerEntity p = context.player();
                if (payload == null || payload.pos() == null) {
                    logWarn("PlaceMarker: пустой payload от " + p.getName().getString());
                    return;
                }
                BlockPos pos = payload.pos();
                if (!p.getWorld().isInBuildLimit(pos) || p.squaredDistanceTo(Vec3d.ofCenter(pos)) > 400.0 * 400.0) {
                    p.sendMessage(Text.literal("Слишком далеко для метки"), true);
                    return;
                }
                place(p, "", pos, payload.isPublic());
            } catch (Exception e) {
                logError("PlaceMarker", e);
                try {
                    context.player().sendMessage(Text.literal("Не удалось поставить метку (ошибка сервера)"), true);
                } catch (Exception ignored) {}
            }
        });

        // Клиент поменял цвета в настройках: перекрашиваем его метки.
        ServerPlayNetworking.registerGlobalReceiver(SettingsPayload.ID, (payload, context) -> {
            try {
                ServerPlayerEntity p = context.player();
                if (payload == null) return;
                int[] c = {0xFF000000 | (payload.friendColor() & 0xFFFFFF),
                           0xFF000000 | (payload.publicColor() & 0xFFFFFF)};
                settings.put(p.getUuid(), c);
                List<Stored> mine = data.markers.get(p.getUuidAsString());
                if (mine != null) {
                    for (Stored s : mine) s.color = s.isPublic ? c[1] : c[0];
                    save();
                    syncAllFull(context.server());
                }
            } catch (Exception e) {
                logError("Settings", e);
            }
        });

        ServerLifecycleEvents.SERVER_STARTED.register(FriendMarks::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            try { save(); } catch (Exception e) { logError("Save on stop", e); }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            try {
                ServerPlayerEntity p = handler.player;
                data.names.put(p.getUuidAsString(), p.getName().getString());
                save();
                syncFull(p); // только вошедшему — полный снимок
            } catch (Exception e) {
                logError("Join sync", e);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            try {
                settings.remove(handler.player.getUuid());
            } catch (Exception e) {
                logError("Disconnect cleanup", e);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> registerCommands(dispatcher));
    }

    // ------------------------------------------------------------------ хранение

    static void load(MinecraftServer server) {
        file = server.getSavePath(WorldSavePath.ROOT).resolve("friendmarks.json");
        data = new Data();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                Data d = GSON.fromJson(r, Data.class);
                if (d != null) data = d;
            } catch (Exception e) {
                System.err.println("[FriendMarks] Не удалось прочитать friendmarks.json: " + e);
            }
        }
        if (data.markers == null) data.markers = new HashMap<>();
        if (data.friends == null) data.friends = new HashMap<>();
        if (data.names == null) data.names = new HashMap<>();
    }

    static void save() {
        if (file == null) return;
        try {
            Files.writeString(file, GSON.toJson(data));
        } catch (Exception e) {
            System.err.println("[FriendMarks] Не удалось сохранить friendmarks.json: " + e);
        }
    }

    // ------------------------------------------------------------------ видимость и синхронизация

    static boolean isMutual(String a, String b) {
        return data.friends.getOrDefault(a, Set.of()).contains(b)
                && data.friends.getOrDefault(b, Set.of()).contains(a);
    }

    static String nameOf(String uuid) {
        return data.names.getOrDefault(uuid, "?");
    }

    /** Метка видна: её владельцу, его взаимным друзьям, а публичная — всем. */
    static List<Marker> visibleFor(ServerPlayerEntity viewer) {
        String v = viewer.getUuidAsString();
        List<Marker> out = new ArrayList<>();
        for (Map.Entry<String, List<Stored>> e : data.markers.entrySet()) {
            String owner = e.getKey();
            boolean allowed = owner.equals(v) || isMutual(owner, v);
            for (Stored s : e.getValue()) {
                if (allowed || s.isPublic) {
                    int color = s.color != 0 ? s.color : (s.isPublic ? DEFAULT_PUBLIC : DEFAULT_FRIEND);
                    out.add(new Marker(nameOf(owner), s.name, s.dimension, s.x, s.y, s.z, s.isPublic, color));
                }
            }
        }
        return out;
    }

    static void logWarn(String msg) {
        System.err.println("[FriendMarks] WARN: " + msg);
    }

    static void logError(String where, Throwable e) {
        System.err.println("[FriendMarks] ERROR in " + where + ": " + e.getMessage());
        e.printStackTrace(System.err);
    }

    /** Полный снимок — при входе, смене дружбы, смене цвета и при любом сомнении в синхроне. */
    static void syncFull(ServerPlayerEntity p) {
        try {
            if (!ServerPlayNetworking.canSend(p, MarkersPayload.ID)) return;
            ServerPlayNetworking.send(p, new MarkersPayload(visibleFor(p)));
        } catch (Exception e) {
            logError("syncFull → " + p.getName().getString(), e);
        }
    }

    static void syncAllFull(MinecraftServer server) {
        if (server == null) return;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            syncFull(p);
        }
    }

    /** Старый метод оставлен для совместимости — теперь шлёт полный снимок. */
    static void sync(ServerPlayerEntity p) {
        syncFull(p);
    }

    static void syncAll(MinecraftServer server) {
        syncAllFull(server);
    }

    /** Безопасная отправка delta; при ошибке — fallback на полный снимок этому игроку. */
    static void sendDeltaSafe(ServerPlayerEntity p, MarkerDeltaPayload payload) {
        try {
            if (ServerPlayNetworking.canSend(p, MarkerDeltaPayload.ID)) {
                ServerPlayNetworking.send(p, payload);
                return;
            }
            // Клиент без delta — пробуем полный снимок
            syncFull(p);
        } catch (Exception e) {
            logError("sendDelta → " + p.getName().getString(), e);
            try {
                syncFull(p);
            } catch (Exception e2) {
                logError("fallback syncFull", e2);
            }
        }
    }

    /** Delta: добавить/обновить одну метку только тем, кому она видна. */
    static void sendAdd(MinecraftServer server, Marker marker, boolean isPublic, String ownerId) {
        if (server == null || marker == null) return;
        try {
            MarkerDeltaPayload payload = MarkerDeltaPayload.of(MarkerDeltaPayload.Op.add(marker));
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                String v = p.getUuidAsString();
                boolean canSee = ownerId.equals(v) || isPublic || isMutual(ownerId, v);
                if (canSee) sendDeltaSafe(p, payload);
            }
        } catch (Exception e) {
            logError("sendAdd", e);
            syncAllFull(server);
        }
    }

    /** Delta: удалить одну метку у всех, кто мог её видеть. */
    static void sendRemove(MinecraftServer server, String ownerId, String ownerName, String markerName, boolean wasPublic) {
        if (server == null) return;
        try {
            MarkerDeltaPayload payload = MarkerDeltaPayload.of(
                    MarkerDeltaPayload.Op.remove(ownerName, markerName));
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                String v = p.getUuidAsString();
                boolean couldSee = ownerId.equals(v) || wasPublic || isMutual(ownerId, v);
                if (couldSee) sendDeltaSafe(p, payload);
            }
        } catch (Exception e) {
            logError("sendRemove", e);
            syncAllFull(server);
        }
    }

    /** Delta: очистить все метки владельца. */
    static void sendClearOwner(MinecraftServer server, String ownerId, String ownerName) {
        if (server == null) return;
        try {
            MarkerDeltaPayload payload = MarkerDeltaPayload.of(MarkerDeltaPayload.Op.clear(ownerName));
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                sendDeltaSafe(p, payload);
            }
        } catch (Exception e) {
            logError("sendClearOwner", e);
            syncAllFull(server);
        }
    }

    // ------------------------------------------------------------------ постановка метки

    static int colorFor(ServerPlayerEntity p, boolean pub) {
        int[] c = settings.get(p.getUuid());
        if (c == null) return pub ? DEFAULT_PUBLIC : DEFAULT_FRIEND;
        return pub ? c[1] : c[0];
    }

    static void place(ServerPlayerEntity p, String rawName, BlockPos pos, boolean pub) {
        List<Stored> list = data.markers.computeIfAbsent(p.getUuidAsString(), k -> new ArrayList<>());
        if (list.size() >= MAX_MARKERS) {
            p.sendMessage(Text.literal("Слишком много меток (максимум " + MAX_MARKERS + "). /mark remove <имя>"), true);
            return;
        }

        String name = rawName.trim();
        if (name.isEmpty()) name = "Метка " + (list.size() + 1);
        if (name.length() > 32) name = name.substring(0, 32);
        final String n = name;

        list.removeIf(s -> s.name.equalsIgnoreCase(n)); // метка с тем же именем заменяется

        Stored s = new Stored();
        s.name = n;
        s.dimension = p.getWorld().getRegistryKey().getValue().toString();
        s.x = pos.getX();
        s.y = pos.getY();
        s.z = pos.getZ();
        s.isPublic = pub;
        s.color = colorFor(p, pub);
        list.add(s);

        save();
        MinecraftServer server = p.getServer();
        if (server != null) {
            Marker marker = new Marker(p.getName().getString(), n, s.dimension, s.x, s.y, s.z, pub, s.color);
            sendAdd(server, marker, pub, p.getUuidAsString());
        }
        p.sendMessage(Text.literal("Метка «" + n + "» (" + s.x + " " + s.y + " " + s.z + ") — видна: "
                + (pub ? "всем с модом" : "тебе и друзьям")), true);
    }

    // ------------------------------------------------------------------ команды

    static final SuggestionProvider<ServerCommandSource> PLAYER_NAMES =
            (ctx, b) -> CommandSource.suggestMatching(new ArrayList<>(data.names.values()), b);

    static final SuggestionProvider<ServerCommandSource> MY_MARKS = (ctx, b) -> {
        List<String> out = new ArrayList<>();
        ServerPlayerEntity p = ctx.getSource().getPlayer();
        if (p != null) {
            for (Stored s : data.markers.getOrDefault(p.getUuidAsString(), List.of())) out.add(s.name);
        }
        return CommandSource.suggestMatching(out, b);
    };

    static void registerCommands(CommandDispatcher<ServerCommandSource> d) {
        d.register(literal("mark")
                .then(literal("add")
                        .executes(c -> addMark(c, "", false))
                        .then(argument("name", StringArgumentType.greedyString())
                                .executes(c -> addMark(c, StringArgumentType.getString(c, "name"), false))))
                .then(literal("addpublic")
                        .executes(c -> addMark(c, "", true))
                        .then(argument("name", StringArgumentType.greedyString())
                                .executes(c -> addMark(c, StringArgumentType.getString(c, "name"), true))))
                .then(literal("remove")
                        .then(argument("name", StringArgumentType.greedyString())
                                .suggests(MY_MARKS)
                                .executes(FriendMarks::removeMark)))
                .then(literal("list").executes(FriendMarks::listMarks))
                .then(literal("clear").executes(FriendMarks::clearMarks)));

        d.register(literal("friend")
                .then(literal("add")
                        .then(argument("player", StringArgumentType.word())
                                .suggests(PLAYER_NAMES)
                                .executes(FriendMarks::friendAdd)))
                .then(literal("remove")
                        .then(argument("player", StringArgumentType.word())
                                .suggests(PLAYER_NAMES)
                                .executes(FriendMarks::friendRemove)))
                .then(literal("list").executes(FriendMarks::friendList)));
    }

    /** Команда /mark add [имя]: ставит метку с именем на блок под курсором (серверный луч, до 300 блоков). */
    static int addMark(CommandContext<ServerCommandSource> c, String rawName, boolean pub) throws CommandSyntaxException {
        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
        HitResult hit = p.raycast(300, 1.0f, false);
        BlockPos pos = hit.getType() == HitResult.Type.BLOCK
                ? ((BlockHitResult) hit).getBlockPos().up()
                : p.getBlockPos();
        place(p, rawName, pos, pub);
        return 1;
    }

    static int removeMark(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerCommandSource src = c.getSource();
        ServerPlayerEntity p = src.getPlayerOrThrow();
        String n = StringArgumentType.getString(c, "name").trim();
        List<Stored> list = data.markers.getOrDefault(p.getUuidAsString(), new ArrayList<>());
        Stored removed = null;
        for (Stored s : list) {
            if (s.name.equalsIgnoreCase(n)) {
                removed = s;
                break;
            }
        }
        if (removed == null || !list.remove(removed)) {
            src.sendError(Text.literal("У тебя нет метки «" + n + "»"));
            return 0;
        }
        save();
        sendRemove(src.getServer(), p.getUuidAsString(), p.getName().getString(), removed.name, removed.isPublic);
        src.sendFeedback(() -> Text.literal("Метка «" + n + "» удалена"), false);
        return 1;
    }

    static int clearMarks(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerCommandSource src = c.getSource();
        ServerPlayerEntity p = src.getPlayerOrThrow();
        data.markers.remove(p.getUuidAsString());
        save();
        sendClearOwner(src.getServer(), p.getUuidAsString(), p.getName().getString());
        src.sendFeedback(() -> Text.literal("Все твои метки удалены"), false);
        return 1;
    }

    static int listMarks(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerCommandSource src = c.getSource();
        ServerPlayerEntity p = src.getPlayerOrThrow();
        List<Stored> list = data.markers.getOrDefault(p.getUuidAsString(), List.of());
        if (list.isEmpty()) {
            src.sendFeedback(() -> Text.literal("У тебя нет меток. Нажми M или напиши /mark add <имя>"), false);
            return 1;
        }
        StringBuilder sb = new StringBuilder("Твои метки:");
        for (Stored s : list) {
            sb.append("\n • ").append(s.name).append(" — ").append(s.x).append(' ').append(s.y).append(' ').append(s.z)
                    .append(s.isPublic ? " [для всех]" : " [друзья]");
        }
        src.sendFeedback(() -> Text.literal(sb.toString()), false);
        return 1;
    }

    // ------------------------------------------------------------------ друзья

    static String findUuid(String name) {
        for (Map.Entry<String, String> e : data.names.entrySet()) {
            if (e.getValue().equalsIgnoreCase(name)) return e.getKey();
        }
        return null;
    }

    static int friendAdd(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerCommandSource src = c.getSource();
        ServerPlayerEntity me = src.getPlayerOrThrow();
        String myId = me.getUuidAsString();
        String targetName = StringArgumentType.getString(c, "player");
        String targetId = findUuid(targetName);

        if (targetId == null) {
            src.sendError(Text.literal("Игрок «" + targetName + "» не найден (он должен хоть раз зайти на сервер с модом)"));
            return 0;
        }
        if (targetId.equals(myId)) {
            src.sendError(Text.literal("Себя добавлять не нужно :)"));
            return 0;
        }

        data.friends.computeIfAbsent(myId, k -> new LinkedHashSet<>()).add(targetId);
        save();

        ServerPlayerEntity other = src.getServer().getPlayerManager().getPlayer(UUID.fromString(targetId));
        String shownName = nameOf(targetId);
        String myName = me.getName().getString();

        if (isMutual(myId, targetId)) {
            src.sendFeedback(() -> Text.literal("Теперь вы с " + shownName + " друзья. Метки для друзей видны вам обоим."), false);
            if (other != null) other.sendMessage(Text.literal("Теперь вы с " + myName + " друзья. Метки для друзей видны вам обоим."));
        } else {
            src.sendFeedback(() -> Text.literal("Запрос отправлен. " + shownName + " должен написать /friend add " + myName), false);
            if (other != null) other.sendMessage(Text.literal(myName + " хочет добавить тебя в друзья. Чтобы принять: /friend add " + myName));
        }
        syncAll(src.getServer());
        return 1;
    }

    static int friendRemove(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerCommandSource src = c.getSource();
        ServerPlayerEntity me = src.getPlayerOrThrow();
        String targetName = StringArgumentType.getString(c, "player");
        String targetId = findUuid(targetName);
        Set<String> mine = data.friends.get(me.getUuidAsString());
        if (targetId == null || mine == null || !mine.remove(targetId)) {
            src.sendError(Text.literal("«" + targetName + "» нет в твоём списке друзей"));
            return 0;
        }
        save();
        syncAll(src.getServer());
        src.sendFeedback(() -> Text.literal(nameOf(targetId) + " больше не видит твои метки для друзей"), false);
        return 1;
    }

    static int friendList(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerCommandSource src = c.getSource();
        ServerPlayerEntity me = src.getPlayerOrThrow();
        String id = me.getUuidAsString();
        Set<String> mine = data.friends.getOrDefault(id, Set.of());

        StringBuilder sb = new StringBuilder("Друзья:");
        if (mine.isEmpty()) sb.append(" пока никого");
        for (String o : mine) {
            sb.append("\n • ").append(nameOf(o)).append(isMutual(id, o) ? " ✔" : " (ждёт, пока добавит тебя в ответ)");
        }
        for (Map.Entry<String, Set<String>> e : data.friends.entrySet()) {
            if (e.getValue().contains(id) && !mine.contains(e.getKey())) {
                sb.append("\n • ").append(nameOf(e.getKey())).append(" хочет дружить: /friend add ").append(nameOf(e.getKey()));
            }
        }
        src.sendFeedback(() -> Text.literal(sb.toString()), false);
        return 1;
    }
}
