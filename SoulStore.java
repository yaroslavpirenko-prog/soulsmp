package fan.soulsmp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Состояние игроков и настройки. Лежат в папке мира: soulsmp.json. */
public final class SoulStore {
    public static final class PlayerData {
        public String name = "?";
        public boolean granted;
        public boolean keepFlag;
        public boolean keeping;
        public boolean banished;
        public boolean pending;
        public int wounds;
        public int generation;
    }

    private static final class File {
        /** Сколько ранений выдерживает душа. В вики точного числа нет. */
        int durability = 5;
        Map<String, PlayerData> players = new HashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static File data = new File();
    private static Path path;
    private static String lastSaved = "";

    private SoulStore() {
    }

    public static void load(MinecraftServer server) {
        path = server.getWorldPath(LevelResource.ROOT).resolve("soulsmp.json");
        data = new File();
        lastSaved = "";
        if (!Files.exists(path)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            File loaded = GSON.fromJson(reader, new TypeToken<File>() { }.getType());
            if (loaded != null) {
                data = loaded;
            }
        } catch (IOException | RuntimeException e) {
            // Не затираем испорченный файл пустыми данными: лучше остановить запуск.
            throw new IllegalStateException("Не удалось прочитать " + path, e);
        }
    }

    public static void save() {
        if (path == null) {
            return;
        }
        String json = GSON.toJson(data);
        if (json.equals(lastSaved)) {
            return;
        }
        try {
            Path temp = path.resolveSibling("soulsmp.json.tmp");
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            lastSaved = json;
        } catch (IOException e) {
            SoulSmp.LOGGER.error("Не удалось сохранить {}", path, e);
        }
    }

    public static PlayerData get(UUID id) {
        return data.players.computeIfAbsent(id.toString(), key -> new PlayerData());
    }

    public static int durability() {
        return Math.max(1, data.durability);
    }
}
