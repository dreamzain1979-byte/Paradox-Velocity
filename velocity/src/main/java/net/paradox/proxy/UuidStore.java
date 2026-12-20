package net.paradox.proxy;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/**
 * Maps a Mojang UUID to the UUID the server stores player data under. The first time an owner joins that is the
 * offline UUID of their name (matching existing offline-mode data); it never changes when they rename.
 */
final class UuidStore {
    private final Path file;
    private final Properties props = new Properties();

    UuidStore(Path dir) throws IOException {
        Files.createDirectories(dir);
        file = dir.resolve("uuids.properties");
        if (Files.exists(file)) try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { props.load(r); }
    }

    static UUID offline(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    synchronized UUID dataUuid(UUID mojang, String name) {
        String saved = props.getProperty(mojang.toString());
        if (saved != null) return UUID.fromString(saved);
        UUID data = offline(name);
        // A recycled name must never inherit the previous owner's data.
        if (props.containsValue(data.toString()))
            data = UUID.nameUUIDFromBytes(("ParadoxAuth:" + mojang).getBytes(StandardCharsets.UTF_8));
        set(mojang, data);
        return data;
    }

    synchronized void set(UUID mojang, UUID data) {
        props.setProperty(mojang.toString(), data.toString());
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) { props.store(w, "mojang uuid = data uuid"); }
        catch (IOException e) { throw new IllegalStateException(e); }
    }
}
