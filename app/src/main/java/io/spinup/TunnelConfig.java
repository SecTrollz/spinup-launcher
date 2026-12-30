package io.spinup;

import java.util.Collection;

/** Builds the WireGuard configuration text. Rejects anything that could add lines or settings. */
public final class TunnelConfig {
    private TunnelConfig() {}

    public static String build(String privateKey, String serverKey, String endpoint,
            String dns, Collection<String> apps) {
        check(privateKey, "[A-Za-z0-9+/]{43}=", "phone key");
        check(serverKey, "[A-Za-z0-9+/]{43}=", "server public key");
        check(endpoint, "([A-Za-z0-9.-]+|\\[[0-9A-Fa-f:]+\\]):[0-9]{1,5}", "server address (host:port)");
        check(dns, "[0-9]{1,3}(\\.[0-9]{1,3}){3}", "DNS server (IPv4 address)");
        StringBuilder s = new StringBuilder("[Interface]\nPrivateKey = ").append(privateKey)
                .append("\nAddress = 10.66.0.2/32\nDNS = ").append(dns).append('\n');
        if (!apps.isEmpty()) {
            for (String a : apps) check(a, "[A-Za-z0-9_.]+", "app");
            StringBuilder list = new StringBuilder();
            for (String a : apps) list.append(list.length() == 0 ? "" : ", ").append(a);
            s.append("IncludedApplications = ").append(list).append('\n');
        }
        // ::/0 keeps IPv6 from going around the tunnel.
        return s.append("\n[Peer]\nPublicKey = ").append(serverKey)
                .append("\nEndpoint = ").append(endpoint)
                .append("\nAllowedIPs = 0.0.0.0/0, ::/0\nPersistentKeepalive = 25\n").toString();
    }

    private static void check(String value, String pattern, String what) {
        if (value == null || !value.matches(pattern)) throw new IllegalArgumentException("Invalid " + what);
    }
}
