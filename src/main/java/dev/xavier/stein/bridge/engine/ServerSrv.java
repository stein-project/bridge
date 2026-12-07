/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;

import java.util.Hashtable;

import javax.naming.Context;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

/**
 * The body of ServerAddress.getServerAddress: the server's SRV record ({@code
 * _minecraft._tcp.<host>}), asked only of the IPv4 name servers.
 *
 * <p>Main.main forces the IPv4 stack ({@code java.net.preferIPv4Stack=true}). On Java 8 the JNDI
 * DNS client skipped a name server it could not reach that way; the one in Java 25 sends through a
 * DatagramChannel, which throws UnsupportedAddressTypeException for an IPv6 server, and that
 * exception ends the whole lookup instead of moving to the next server. With an IPv6 name server
 * listed first (common with IPv6 at home), every SRV lookup failed and the game connected to the
 * bare host on 25565: a server that only answers through its SRV record (its domain pointing at the
 * website) never connected nor answered a ping, while the vanilla game reached it.
 *
 * <p>So the lookup reads the name servers the platform gave (the provider URL JNDI writes when it
 * uses them) and asks again with the IPv4 ones only. Everything else is the vanilla method: the
 * same query, the same answer, the host and 25565 on any failure.
 */
public final class ServerSrv {

    private static final String FACTORY = "com.sun.jndi.dns.DnsContextFactory";

    private static volatile boolean told;

    private ServerSrv() {}

    /**
     * ServerAddress.getServerAddress(host): {host, port} from the SRV record, or {host, "25565"}.
     */
    public static Object lookup(Object host) {
        String h = (String) host;
        try {
            Hashtable<String, String> env = new Hashtable<>();
            env.put(Context.INITIAL_CONTEXT_FACTORY, FACTORY);
            env.put(Context.PROVIDER_URL, "dns:");
            env.put("com.sun.jndi.dns.timeout.retries", "1");
            DirContext ctx = new InitialDirContext(env);
            String v4 =
                    Boolean.getBoolean("java.net.preferIPv4Stack")
                            ? ipv4Only(
                                    String.valueOf(ctx.getEnvironment().get(Context.PROVIDER_URL)))
                            : null;
            if (v4 != null) {
                ctx.close();
                env.put(Context.PROVIDER_URL, v4);
                ctx = new InitialDirContext(env);
                if (!told) {
                    told = true;
                    Log.info("net", "SRV lookups skip the IPv6 name servers (IPv4 stack): " + v4);
                }
            }
            try {
                Attributes found = ctx.getAttributes("_minecraft._tcp." + h, new String[] {"SRV"});
                String[] entry = found.get("srv").get().toString().split(" ", 4);
                return new String[] {entry[3], entry[2]};
            } finally {
                ctx.close();
            }
        } catch (Throwable t) {
            return new String[] {h, Integer.toString(25565)};
        }
    }

    /**
     * The provider URL ({@code "dns://1.1.1.1 dns://[2804::4]"}) without its IPv6 servers, or null
     * when there is nothing to drop or nothing would be left.
     */
    public static String ipv4Only(String url) {
        if (url == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        boolean dropped = false;
        for (String server : url.trim().split("\\s+")) {
            if (server.isEmpty()) {
                continue;
            }
            if (server.startsWith("dns://[")) {
                dropped = true;
                continue;
            }
            if (!server.startsWith("dns://")) {
                return null; // not a list of servers: leave it to JNDI
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(server);
        }
        return dropped && out.length() > 0 ? out.toString() : null;
    }
}
