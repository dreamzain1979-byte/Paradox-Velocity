package net.paradox.proxy;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Only answers "does a Mojang account own this name?". The proof of ownership is Velocity's encryption handshake. */
final class PremiumVerificationManager {
    private record Cached(boolean premium, long until) {}
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    /** Mojang UUID of a name, or null if the name isn't premium. */
    UUID lookupUuid(String name) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name))
                .timeout(Duration.ofSeconds(4)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) return null;
        var m = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F]{32})\"").matcher(response.body());
        if (!m.find()) return null;
        return UUID.fromString(m.group(1).replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
    }

    boolean isPremiumName(String name) throws IOException, InterruptedException {
        String key = name.toLowerCase(Locale.ROOT);
        var hit = cache.get(key);
        if (hit != null && hit.until() > System.currentTimeMillis()) return hit.premium();
        var request = HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name))
                .timeout(Duration.ofSeconds(4)).build();
        int code = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (code != 200 && code != 204 && code != 404) throw new IOException("Mojang API returned " + code);
        cache.put(key, new Cached(code == 200, System.currentTimeMillis() + 600_000));
        return code == 200;
    }
}
