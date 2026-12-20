package net.paradox.auth;

import org.bukkit.command.*;
import java.net.InetAddress;
import java.util.stream.Collectors;

record AuthAdminCommand(ParadoxAuth plugin, AuthManager auth, SessionManager sessions, DatabaseManager db) implements CommandExecutor, TabCompleter {
    @Override public java.util.List<String> onTabComplete(CommandSender s, Command c, String alias, String[] raw) {
        boolean edit = c.getName().equals("editpassword");
        String[] a = edit ? withSub(raw) : raw;
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase();
        if (a.length == 1) return java.util.stream.Stream.of("forceunregister", "changepass", "unlink", "setiplimit", "checkip", "reload")
                .filter(x -> x.startsWith(last)).toList();
        String sub = a[0].toLowerCase();
        if (a.length == 2 && !sub.equals("reload")) {
            if (sub.equals("setiplimit") || sub.equals("checkip")) return java.util.List.of("<ip>");
            return org.bukkit.Bukkit.getOnlinePlayers().stream().map(p -> p.getName())
                    .filter(n -> n.toLowerCase().startsWith(last)).toList();
        }
        if (a.length == 3 && sub.equals("changepass")) return java.util.List.of("<new-password>");
        if (a.length == 3 && sub.equals("setiplimit")) return java.util.List.of("<max>");
        return java.util.List.of();
    }

    private static String[] withSub(String[] raw) {
        var out = new String[raw.length + 1];
        out[0] = "changepass";
        System.arraycopy(raw, 0, out, 1, raw.length);
        return out;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] rawArgs) {
        final String[] args = command.getName().equals("editpassword") ? withSub(rawArgs) : rawArgs;
        if (args.length == 0) return false;
        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadAll();
            sender.sendMessage("Reloaded (database changes need a restart).");
            return true;
        }
        if (args.length < 2) return false; // editpassword with missing arguments lands here
        plugin.async(() -> {
            try {
                String target = args[1];
                switch (args[0].toLowerCase()) {
                    case "forceunregister" -> {
                        int n = db.update("DELETE FROM accounts WHERE id=?", AuthManager.id(target));
                        sessions.end(target);
                        auth.clearFails(target);
                        sender.sendMessage("Removed " + n + " account(s).");
                    }
                    case "changepass" -> {
                        if (args.length != 3 || !auth.validPassword(args[2]) || !target.matches("[.\\w]{3,16}")) {
                            sender.sendMessage("Usage: changepass <ExactName> <newpass, 8+ chars>");
                            return;
                        }
                        auth.setPassword(target, args[2]);
                        sessions.end(target);
                        auth.clearFails(target);
                        sender.sendMessage("Password set.");
                    }
                    case "unlink" -> {
                        db.update("UPDATE accounts SET premium=NULL WHERE id=?", AuthManager.id(target));
                        sessions.end(target);
                        sender.sendMessage("Microsoft link removed; backup password kept.");
                    }
                    case "setiplimit" -> {
                        String ip = normal(target);
                        db.update("DELETE FROM ip_limits WHERE ip=?", ip);
                        db.update("INSERT INTO ip_limits(ip,max_accounts) VALUES(?,?)", ip, Integer.parseInt(args[2]));
                        sender.sendMessage("Limit set.");
                    }
                    case "checkip" -> sender.sendMessage("Accounts: " + db.query("SELECT name FROM accounts WHERE reg_ip=?", normal(target))
                            .stream().map(r -> (String) r[0]).collect(Collectors.joining(", ")));
                    default -> sender.sendMessage("Unknown subcommand.");
                }
            } catch (Exception e) {
                sender.sendMessage("Failed: check the arguments and console.");
                plugin.getSLF4JLogger().warn("authadmin failed", e);
            }
        });
        return true;
    }

    private static String normal(String ip) throws Exception {
        if (!ip.matches("[0-9a-fA-F:.]+")) throw new IllegalArgumentException("not an IP");
        return AuthManager.ip(InetAddress.getByName(ip));
    }
}
