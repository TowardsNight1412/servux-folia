package fi.dy.masa.servux.util;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import net.minecraft.server.level.ServerPlayer;

import fi.dy.masa.servux.Reference;
import fi.dy.masa.servux.util.data.tag.CompoundData;

/**
 * ViaVersion aware client-version helper.
 *
 * <p>ViaVersion passes plugin channel payloads through unchanged, so a client connecting
 * through Via still uses the Servux protocol of <b>its own</b> Minecraft version. To make a
 * single server jar work with those clients we have to report a per-player protocol version
 * and metadata string instead of the server's own.</p>
 *
 * <p>Via is optional; when it is not installed (or the API changes) we fall back to the
 * server version and behave exactly as before.</p>
 */
public final class ClientProtocol
{
    /** First Minecraft version using the Servux 3/3/2/2/2 protocol family. */
    private static final int PROTOCOL_1_21_11 = 774;

    private ClientProtocol() {}

    /**
     * Via's classes live in its own plugin class loader; the plugin class loader does not see
     * other plugins, so the API has to be looked up through the ViaVersion plugin.
     */
    private static ClassLoader viaLoader()
    {
        try
        {
            final Plugin plugin = Bukkit.getPluginManager().getPlugin("ViaVersion");
            return plugin != null ? plugin.getClass().getClassLoader() : null;
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    /** @return the client protocol version reported by Via, or -1 when unavailable. */
    public static int viaProtocol(ServerPlayer player)
    {
        try
        {
            final ClassLoader loader = viaLoader();

            if (loader == null)
            {
                return -1;
            }

            final Class<?> viaClass = Class.forName("com.viaversion.viaversion.api.Via", true, loader);
            final Object api = viaClass.getMethod("getAPI").invoke(null);
            final Object version = api.getClass()
                    .getMethod("getPlayerVersion", UUID.class)
                    .invoke(api, player.getUUID());

            return version instanceof Integer ? (Integer) version : -1;
        }
        catch (Throwable ignored)
        {
            return -1;
        }
    }

    /** @return the client's Minecraft version name (e.g. "1.21.8"), or the server version. */
    public static String clientMcVersion(ServerPlayer player)
    {
        final int protocol = viaProtocol(player);

        if (protocol < 0)
        {
            return fi.dy.masa.servux.Reference.MC_VERSION;
        }

        try
        {
            final ClassLoader loader = viaLoader();

            if (loader != null)
            {
                final Class<?> versionClass = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion", true, loader);
                final Object version = versionClass.getMethod("getProtocolVersion", int.class).invoke(null, protocol);
                final Object name = version.getClass().getMethod("getName").invoke(version);

                if (name instanceof String s && !s.isEmpty())
                {
                    return s;
                }
            }
        }
        catch (Throwable ignored) {}

        // Fallback table for common protocols when the Via API shape differs.
        return switch (protocol)
        {
            case 763 -> "1.20.1";
            case 764 -> "1.20.2";
            case 765 -> "1.20.4";
            case 766 -> "1.20.6";
            case 767 -> "1.21.1";
            case 768 -> "1.21.3";
            case 769 -> "1.21.4";
            case 770 -> "1.21.5";
            case 771 -> "1.21.6";
            case 772 -> "1.21.8";
            case 773 -> "1.21.10";
            case 774 -> "1.21.11";
            default -> fi.dy.masa.servux.Reference.MC_VERSION;
        };
    }

    /** @return true when the client uses the older (pre 1.21.11) protocol family. */
    public static boolean isLegacy(ServerPlayer player)
    {
        final int protocol = viaProtocol(player);
        return protocol > 0 && protocol < PROTOCOL_1_21_11;
    }

    /** @return true for 1.20.1-1.20.4 clients (only the structures channel exists there). */
    public static boolean isAncient(ServerPlayer player)
    {
        final int protocol = viaProtocol(player);
        return protocol > 0 && protocol <= 765;
    }

    /**
     * Per-player protocol version for a channel: the server reports one version lower
     * for the 1.20.6-1.21.10 family (3/3/2/2/2 -> 2/2/1/1/1), and the original
     * structures-only protocol 1 for 1.20.1-1.20.4.
     */
    public static int versionFor(ServerPlayer player, int serverVersion)
    {
        if (isAncient(player))
        {
            return 1;
        }

        return isLegacy(player) ? Math.max(1, serverVersion - 1) : serverVersion;
    }

    /** Per-player "servux-fabric-<client mc>-<mod version>" metadata string. */
    public static String modString(ServerPlayer player)
    {
        return "servux-fabric-" + clientMcVersion(player) + "-" + Reference.MOD_VERSION;
    }

    /** Copy of the provider metadata with the per-player version and mod string applied. */
    public static CompoundData apply(ServerPlayer player, CompoundData base, int serverVersion)
    {
        final CompoundData copy = base.copy();
        copy.putInt("version", versionFor(player, serverVersion));
        copy.putString("servux", modString(player));
        return copy;
    }
}
