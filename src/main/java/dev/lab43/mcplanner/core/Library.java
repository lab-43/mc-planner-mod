package dev.lab43.mcplanner.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The free builds of mc-planner.com/schematics for the wand: the public list and the public files, the same ones the
 * website gives to everybody. Nothing about the player or the world is sent, nothing is asked before the library is
 * opened, and nothing that costs money is listed (Mojang's usage guidelines).
 */
public final class Library {
    public static final String SITE = "https://www.mc-planner.com";
    private static final Pattern SLUG = Pattern.compile("[a-z0-9-]{1,60}");
    /** a version: the list's `rev` or a file's sha256 */
    private static final Pattern VERSION = Pattern.compile("[0-9a-f]{8,64}");
    private static final Pattern PAGE = Pattern.compile("https://(?:www\\.)?mc-planner\\.com/(?:schematics|explore)/([a-z0-9-]{1,60})/?");
    /** a list or a file bigger than this isn't ours */
    private static final int MAX_LIST = 8 * 1024 * 1024;
    private static final int MAX_FILE = 20 * 1024 * 1024;
    private static final int MAX_BUILDS = 10_000;

    public record Build(String slug, String title, int w, int h, int l, int blocks, List<String> categories, String rev) {
        public boolean matches(String query) {
            String q = query.strip().toLowerCase(Locale.ROOT);
            if (q.isEmpty()) return true;
            String hay = (title + " " + String.join(" ", categories)).toLowerCase(Locale.ROOT);
            for (String word : q.split("\\s+")) if (!hay.contains(word)) return false;
            return true;
        }
    }

    private Library() {}

    /** The free builds of the website's list, newest first (read as data from another place: checked, cut to length). */
    public static List<Build> parse(String json) {
        List<Build> out = new ArrayList<>();
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject() || !root.getAsJsonObject().has("builds") || !root.getAsJsonObject().get("builds").isJsonArray()) return out;
        JsonArray builds = root.getAsJsonObject().getAsJsonArray("builds");
        for (JsonElement e : builds) {
            if (out.size() >= MAX_BUILDS) break;
            try {
                JsonObject b = e.getAsJsonObject();
                String slug = b.get("slug").getAsString();
                String title = b.get("title").getAsString().strip();
                // a price (or anything but "none"): not listed here
                if (b.has("price") && !b.get("price").isJsonNull()) continue;
                JsonArray size = b.getAsJsonArray("size");
                int w = size.get(0).getAsInt(), h = size.get(1).getAsInt(), l = size.get(2).getAsInt(), blocks = b.get("blocks").getAsInt();
                if (!SLUG.matcher(slug).matches() || title.isEmpty() || w < 1 || h < 1 || l < 1 || w > 4096 || h > 4096 || l > 4096 || blocks < 1) continue;
                List<String> cats = new ArrayList<>();
                if (b.has("categories") && b.get("categories").isJsonArray()) {
                    for (JsonElement c : b.getAsJsonArray("categories")) if (cats.size() < 8 && c.isJsonPrimitive()) cats.add(c.getAsString());
                }
                // which version it is (a build that's fixed gets another): its file is asked for again then
                String rev = b.has("rev") && b.get("rev").isJsonPrimitive() ? b.get("rev").getAsString() : "";
                if (!VERSION.matcher(rev).matches()) rev = String.format(Locale.ROOT, "%08x", (rev + blocks).hashCode());
                out.add(new Build(slug, title.length() > 80 ? title.substring(0, 80) : title, w, h, l, blocks, List.copyOf(cats), rev));
            } catch (RuntimeException ex) {
                // a build that isn't as it should be: left out
            }
        }
        return out;
    }

    public static CompletableFuture<List<Build>> list(String userAgent) {
        return Http.client().sendAsync(Http.request(SITE + "/schematics/catalog.json", userAgent).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
                .thenApply(r -> {
                    if (r.statusCode() != 200 || r.body().length > MAX_LIST) throw new CompletionException(new IOException("HTTP " + r.statusCode()));
                    return parse(new String(r.body(), java.nio.charset.StandardCharsets.UTF_8));
                });
    }

    /** where a version of a build's file is kept: the instance's schematics folder, in a folder of its own */
    public static Path fileOf(Path schematics, String slug, String version) {
        if (!SLUG.matcher(slug).matches() || !VERSION.matcher(version).matches()) throw new IllegalArgumentException(slug);
        return schematics.resolve("MC Planner").resolve(slug + "-" + version.substring(0, 8) + ".litematic");
    }

    /** a free build kept by {@link #file} (its lowest layer is the ground) */
    public static boolean isOurs(Path schematics, Path file) {
        Path dir = file.toAbsolutePath().normalize().getParent();
        return dir != null && dir.equals(schematics.resolve("MC Planner").toAbsolutePath().normalize());
    }

    /**
     * The build a placed schematic is, when it's one of mc-planner.com's: the source link to its page, and the website's
     * own file name (as in the app, apps/web buildUpdates.ts). Null: someone's own file.
     */
    public static String slugOf(String sourceUrl, String file) {
        if (sourceUrl == null || file == null) return null;
        Matcher m = PAGE.matcher(sourceUrl);
        if (!m.matches()) return null;
        return Pattern.matches(Pattern.quote(m.group(1)) + "( ?\\(\\d+\\))?\\.litematic", file) ? m.group(1) : null;
    }

    /** The build's newest public file, kept on this computer ({@code version}: the list's, asked for once each). */
    public static CompletableFuture<Path> file(Path schematics, String slug, String version, String userAgent) {
        Path to = fileOf(schematics, slug, version);
        // (the website's copy can be a moment older than its list: asked again after a day)
        boolean here = Files.isRegularFile(to);
        if (here && to.toFile().lastModified() > System.currentTimeMillis() - 24 * 3600_000L) return CompletableFuture.completedFuture(to);
        return get(slug, userAgent).handle((bytes, e) -> {
            if (bytes != null) return save(to, bytes);
            if (here) return to;
            throw e instanceof CompletionException c ? c : new CompletionException(e);
        });
    }

    /**
     * The file of a build that's placed in the plan, when the website's newest one is the very file the plan means (its
     * sha256). Null: it's another version, or not public.
     */
    public static CompletableFuture<Path> placed(Path schematics, String slug, String sha256, String userAgent) {
        Path to = fileOf(schematics, slug, sha256);
        return get(slug, userAgent).thenApply(bytes -> SchematicFiles.sha256(bytes).equals(sha256) ? save(to, bytes) : null);
    }

    private static CompletableFuture<byte[]> get(String slug, String userAgent) {
        String url = SITE + "/schematics/" + slug + "/files/latest/" + slug + ".litematic";
        return Http.client().sendAsync(Http.request(url, userAgent).GET().build(), HttpResponse.BodyHandlers.ofByteArray()).thenApply(r -> {
            if (r.statusCode() != 200 || r.body().length == 0 || r.body().length > MAX_FILE) throw new CompletionException(new IOException("HTTP " + r.statusCode()));
            return r.body();
        });
    }

    private static Path save(Path to, byte[] bytes) {
        try {
            Files.createDirectories(to.getParent());
            Path tmp = Files.createTempFile(to.getParent(), ".build", ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
            return to;
        } catch (IOException e) {
            throw new CompletionException(e);
        }
    }
}
