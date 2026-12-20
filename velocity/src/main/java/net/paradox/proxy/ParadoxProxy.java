package net.paradox.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.*;
import com.velocitypowered.api.event.connection.*;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.util.GameProfile;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Plugin(id = "paradoxauth", name = "ParadoxAuthProxy", version = "1.0.0",
        dependencies = @Dependency(id = "floodgate", optional = true))
public final class ParadoxProxy {
    /** Players joining this hostname skip Microsoft login and must use a password. */
    private static final String CRACKED_PREFIX = "cracked.";
    private final PremiumVerificationManager premium = new PremiumVerificationManager();
    private final Map<String, Boolean> premiumName = new ConcurrentHashMap<>();
    private final Logger log;

    private final ProxyServer server;
    private final UuidStore uuids;

    @Inject public ParadoxProxy(Logger log, ProxyServer server, @DataDirectory Path dir) throws java.io.IOException {
        this.log = log;
        this.server = server;
        this.uuids = new UuidStore(dir);
        registerLinkCommand(); // not tied to a lifecycle event, so it compiles on Velocity 3.x and 4.x
    }

    /**
     * Console only: /pdxlink OldName NewName. For players who renamed BEFORE their first login here; points the new
     * Microsoft name at the data that was saved under the old name.
     */
    private void registerLinkCommand() {
        server.getCommandManager().register(server.getCommandManager().metaBuilder("pdxlink").plugin(this).build(), new SimpleCommand() {
            @Override public void execute(Invocation inv) {
                var src = inv.source();
                if (inv.arguments().length != 2) { src.sendPlainMessage("Usage: pdxlink <OldName> <NewName>"); return; }
                server.getScheduler().buildTask(ParadoxProxy.this, () -> {
                    try {
                        UUID mojang = premium.lookupUuid(inv.arguments()[1]);
                        if (mojang == null) { src.sendPlainMessage("That new name is not a Microsoft account."); return; }
                        uuids.set(mojang, UuidStore.offline(inv.arguments()[0]));
                        src.sendPlainMessage("Linked. " + inv.arguments()[1] + " now uses " + inv.arguments()[0] + "'s data.");
                    } catch (Exception e) { src.sendPlainMessage("Lookup failed, try again."); }
                }).schedule();
            }
            @Override public boolean hasPermission(Invocation inv) { return inv.source() instanceof ConsoleCommandSource; }
        });
    }

    @Subscribe
    public EventTask onPreLogin(PreLoginEvent event) {
        String name = event.getUsername();
        if (!name.matches("\\w{3,16}")) { // e.g. ".DreamZain": can't be a Microsoft name, so it's a cracked/Bedrock name
            premiumName.put(name, false);
            return null;
        }
        return EventTask.async(() -> {
            try {
                boolean owned = premium.isPremiumName(name);
                premiumName.put(name, owned);
                boolean cracked = event.getConnection().getVirtualHost()
                        .map(h -> h.getHostString().toLowerCase(Locale.ROOT).startsWith(CRACKED_PREFIX)).orElse(false);
                if (owned && !cracked) event.setResult(PreLoginEvent.PreLoginComponentResult.forceOnlineMode());
            } catch (Exception e) {
                log.warn("Premium lookup failed for {}", name, e);
                event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
                        Component.text("Can't reach Mojang right now. Try again shortly.")));
            }
        });
    }

    @Subscribe(order = PostOrder.LAST)
    public void onProfile(GameProfileRequestEvent event) {
        var current = event.getGameProfile();
        String name = current.getName();
        String type, mojang = "";
        UUID id = current.getId();
        if (isBedrock(id)) {
            type = "bedrock";
        } else {
            if (event.isOnlineMode()) {
                type = "premium";
                mojang = id.toString();
                id = uuids.dataUuid(id, name); // stays the same after a Microsoft name change
            } else {
                type = premiumName.getOrDefault(name, true) ? "cracked-premium-name" : "cracked";
                id = UuidStore.offline(name); // matches existing offline-mode player data
            }
        }
        var props = new ArrayList<>(current.getProperties());
        props.removeIf(p -> p.getName().equals("pdx"));
        props.add(new GameProfile.Property("pdx", type + "|" + mojang + "|" + UUID.randomUUID(), ""));
        event.setGameProfile(current.withId(id).withProperties(props));
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        var p = event.getPlayer();
        if (!p.getUsername().matches("[.\\w]{3,16}") && !isBedrock(p.getUniqueId()))
            event.setResult(ResultedEvent.ComponentResult.denied(Component.text("Invalid username.")));
    }

    private boolean isBedrock(UUID id) {
        try {
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return (boolean) api.getMethod("isFloodgatePlayer", UUID.class).invoke(instance, id);
        } catch (ClassNotFoundException e) {
            return false;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
