package dev.lab43.mcplanner.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Which chest belongs to which planned building, per Minecraft world. Kept in {@code config/mcplanner-chests.json}. */
public final class ChestBook {
    private static final Logger LOG = LoggerFactory.getLogger("MC Planner");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** per world: enough for a big project, and a damaged file can't fill the screen */
    public static final int MAX_PER_WORLD = 200;

    public static final String TRACK = "track";
    public static final String AUTO = "auto";

    /** One chest. Gson fills the fields. */
    public static final class Chest {
        public String dimension;
        public int x, y, z;
        /** the plan object's id */
        public String object;
        /** {@link #TRACK} or {@link #AUTO} */
        public String mode = TRACK;
        /** what was in it when it was last seen (item → count), for the label */
        public Map<String, Integer> stock = new HashMap<>();

        public boolean at(String dim, int px, int py, int pz) {
            return dim.equals(dimension) && x == px && y == py && z == pz;
        }

        public boolean auto() {
            return AUTO.equals(mode);
        }
    }

    private static final class Data {
        Map<String, List<Chest>> worlds = new HashMap<>();
    }

    private final Path file;
    private Data data = new Data();

    public ChestBook(Path file) {
        this.file = file;
        try {
            Data d = GSON.fromJson(Files2.read(file), Data.class);
            if (d != null && d.worlds != null) {
                for (Map.Entry<String, List<Chest>> e : d.worlds.entrySet()) {
                    List<Chest> ok = new ArrayList<>();
                    if (e.getValue() != null) {
                        for (Chest c : e.getValue()) {
                            if (c == null || c.dimension == null || c.object == null || ok.size() >= MAX_PER_WORLD) continue;
                            if (c.stock == null) c.stock = new HashMap<>();
                            if (!AUTO.equals(c.mode)) c.mode = TRACK;
                            ok.add(c);
                        }
                    }
                    data.worlds.put(e.getKey(), ok);
                }
            }
        } catch (NoSuchFileException e) {
            // none yet
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read {} ({}); starting without chests", file, e.toString());
        }
    }

    /** the chests of a world (a copy; {@code world} null: none) */
    public List<Chest> in(String world) {
        List<Chest> l = world == null ? null : data.worlds.get(world);
        return l == null ? List.of() : List.copyOf(l);
    }

    public Chest at(String world, String dimension, int x, int y, int z) {
        for (Chest c : in(world)) if (c.at(dimension, x, y, z)) return c;
        return null;
    }

    public Chest of(String world, String object) {
        for (Chest c : in(world)) if (c.object.equals(object)) return c;
        return null;
    }

    /** This chest is this building's from now on (a building has one chest, a chest one building). */
    public Chest bind(String world, String dimension, int x, int y, int z, String object, String mode) {
        List<Chest> l = data.worlds.computeIfAbsent(world, k -> new ArrayList<>());
        l.removeIf(c -> c.at(dimension, x, y, z) || c.object.equals(object));
        while (l.size() >= MAX_PER_WORLD) l.remove(0);
        Chest c = new Chest();
        c.dimension = dimension;
        c.x = x;
        c.y = y;
        c.z = z;
        c.object = object;
        c.mode = AUTO.equals(mode) ? AUTO : TRACK;
        l.add(c);
        save();
        return c;
    }

    public void unbind(String world, Chest c) {
        List<Chest> l = data.worlds.get(world);
        if (l != null && l.remove(c)) save();
    }

    public void save() {
        try {
            Files2.writeAtomic(file, GSON.toJson(data), false);
        } catch (IOException e) {
            LOG.warn("Could not save {}: {}", file, e.toString());
        }
    }
}
