package net.zaminmc.armorrepair.macro;

/**
 * The one pure piece of the placeholder machinery: splitting Minecraft's
 * "host[:port]" server address string into its parts. Minecraft-free so
 * the headless rig can test it; ${server-ip}/${server-port} resolve
 * through this.
 */
public final class MacroPlaceholders {

    private MacroPlaceholders() {
    }

    /**
     * Split "host:port" into {host, port}. The port is the part after
     * the LAST colon when it is digits (IPv6-literal addresses keep
     * their colons intact) - anything else is the default port.
     */
    public static String[] splitHostPort(String address, String defaultPort) {
        if (address == null || address.isEmpty()) {
            return new String[]{"", ""};
        }
        int cut = address.lastIndexOf(':');
        if (cut > address.lastIndexOf(']') && cut + 1 < address.length()
                && digits(address.substring(cut + 1))) {
            return new String[]{address.substring(0, cut),
                    address.substring(cut + 1)};
        }
        return new String[]{address, defaultPort};
    }

    private static boolean digits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
