package fi.alavesa.phone.resourcepack;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Reflection bridge to PackCombiner (no compile-time dependency, nothing breaks when PackCombiner is absent or too old).
 * Usage in a pack-producing plugin:
 *   - after (re)building the pack:      PackCombinerHook.register(plugin.getName(), zipPath, PRIORITY); PackCombinerHook.updated(plugin.getName(), true);
 *   - before pushing the pack to a player or opening an extra HTTP port:   if (PackCombinerHook.handlingDelivery()) skip it;
 *   - onDisable:                         PackCombinerHook.unregister(plugin.getName());
 */
public final class PackCombinerHook {
    private PackCombinerHook() { }

    /** The pack id PackCombiner sends its combined pack under. */
    public static final UUID COMBINED_ID = UUID.nameUUIDFromBytes("fi.alavesa.packcombiner:pack".getBytes(StandardCharsets.UTF_8));

    private static Object service() {
        try {
            Plugin pc = Bukkit.getPluginManager().getPlugin("PackCombiner");
            if (pc == null || !pc.isEnabled()) return null;
            Class<?> type = Class.forName("fi.alavesa.packcombiner.api.PackCombinerService", true, pc.getClass().getClassLoader());
            var reg = Bukkit.getServicesManager().getRegistration(type);
            return reg == null ? null : reg.getProvider();
        } catch (Throwable t) { return null; }
    }

    private static Object call(String name, Class<?>[] types, Object... args) {
        Object s = service();
        if (s == null) return null;
        try { Method m = s.getClass().getMethod(name, types); m.setAccessible(true); return m.invoke(s, args); }
        catch (Throwable t) { return null; }
    }

    public static boolean present() { return service() != null; }

    /** True only while PackCombiner is delivering a good combined pack; evaluate at send time. */
    public static boolean handlingDelivery() { return Boolean.TRUE.equals(call("isCombinerHandlingDelivery", new Class<?>[0])); }

    public static void register(String pluginId, Path zipOrDir, int priority) { call("registerSource", new Class<?>[]{String.class, Path.class, int.class}, pluginId, zipOrDir, priority); }

    public static void unregister(String pluginId) { call("unregisterSource", new Class<?>[]{String.class}, pluginId); }

    public static void updated(String pluginId, boolean push) { call("notifySourceUpdated", new Class<?>[]{String.class, boolean.class}, pluginId, push); }

    /**
     * A plugin that skips its own push never sees a status event for its own pack id, so features gated on "my pack
     * loaded" would stay off. This re-fires the combined pack's status under {@code ownPackId} (only while PackCombiner
     * handles delivery), so the plugin's existing PlayerResourcePackStatusEvent handler keeps working unchanged.
     */
    public static void bridgeStatus(Plugin plugin, UUID ownPackId) {
        Bukkit.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onStatus(PlayerResourcePackStatusEvent e) {
                if (!e.getID().equals(COMBINED_ID) || !handlingDelivery()) return;
                Bukkit.getPluginManager().callEvent(new PlayerResourcePackStatusEvent(e.getPlayer(), ownPackId, e.getStatus()));
            }
        }, plugin);
    }
}
