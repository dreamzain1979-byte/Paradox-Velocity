package net.paradox.auth;

import java.util.UUID;

/** Reflection so the plugin still loads without Floodgate. Bedrock players are Xbox-authenticated by Floodgate. */
final class FloodgateHook {
    private static Object api() {
        try {
            return Class.forName("org.geysermc.floodgate.api.FloodgateApi").getMethod("getInstance").invoke(null);
        } catch (Throwable t) { return null; }
    }

    static boolean isBedrock(UUID id) {
        Object api = api();
        if (api == null) return false;
        try { return (boolean) api.getClass().getMethod("isFloodgatePlayer", UUID.class).invoke(api, id); }
        catch (Throwable t) { return false; }
    }

    /** Floodgate's name prefix (default "."), or null when Floodgate isn't installed. */
    static String prefix() {
        Object api = api();
        if (api == null) return null;
        try { return (String) api.getClass().getMethod("getPlayerPrefix").invoke(api); }
        catch (Throwable t) { return "."; }
    }
}
