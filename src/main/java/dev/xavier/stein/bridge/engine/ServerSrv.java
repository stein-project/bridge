/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;

import java.lang.reflect.Method;
import java.util.Hashtable;
import java.util.ServiceLoader;

import javax.naming.Context;
import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.spi.InitialContextFactory;

/**
 * The body of ServerAddress.getServerAddress: the server's SRV record ({@code
 * _minecraft._tcp.<host>}), asked only of the IPv4 name servers.
 *
 * <p>Two things broke the vanilla lookup on Java 25, and either one sent the game to the bare host
 * on 25565: a server that only answers through its SRV record (its domain pointing at the website)
 * never connected nor answered a ping, while the vanilla game reached it.
 *
 * <ul>
 *   <li>The game's Netty installs a JNDI factory builder (the server block list) that creates the
 *       DNS factory by reflection; the module system refuses that ({@code com.sun.jndi.dns} is not
 *       exported), so every {@code InitialDirContext} failed. The factory comes here from its
 *       module's service instead, and the block list is asked directly, as the builder did.
 *   <li>Main.main forces the IPv4 stack ({@code java.net.preferIPv4Stack=true}). The JNDI DNS
 *       client of Java 8 skipped a name server it could not reach that way; the one in Java 25
 *       throws UnsupportedAddressTypeException for an IPv6 server and ends the whole lookup. So the
 *       lookup reads the name servers the platform gave and asks the IPv4 ones only.
 * </ul>
 *
 * <p>Everything else is the vanilla method: the same query, the same answer, the host and 25565 on
 * any failure.
 */
public final class ServerSrv {

    private static final String FACTORY = "com.sun.jndi.dns.DnsContextFactory";

    private static volatile InitialContextFactory factory;

    private static volatile Method blocked;

    private static volatile boolean toldServers;

    private static volatile boolean toldFailure;

    private ServerSrv() {}

    /**
     * ServerAddress.getServerAddress(host): {host, port} from the SRV record, or {host, "25565"}.
     */
    public static Object lookup(Object host) {
        String h = (String) host;
        String name = "_minecraft._tcp." + h;
        try {
            if (isBlocked(name)) {
                return fallback(h); // the block list answers nothing, as the vanilla builder's
            }
            Hashtable<String, String> env = new Hashtable<>();
            env.put(Context.INITIAL_CONTEXT_FACTORY, FACTORY);
            env.put(Context.PROVIDER_URL, "dns:");
            env.put("com.sun.jndi.dns.timeout.retries", "1");
            DirContext ctx = open(env);
            String v4 =
                    Boolean.getBoolean("java.net.preferIPv4Stack")
                            ? ipv4Only(
                                    String.valueOf(ctx.getEnvironment().get(Context.PROVIDER_URL)))
                            : null;
            if (v4 != null) {
                ctx.close();
                env.put(Context.PROVIDER_URL, v4);
                ctx = open(env);
                if (!toldServers) {
                    toldServers = true;
                    Log.info("net", "SRV lookups skip the IPv6 name servers (IPv4 stack): " + v4);
                }
            }
            try {
                Attributes found = ctx.getAttributes(name, new String[] {"SRV"});
                Attribute srv = found.get("srv");
                if (srv == null) {
                    return fallback(h); // no SRV record: most servers
                }
                String[] entry = srv.get().toString().split(" ", 4);
                return new String[] {entry[3], entry[2]};
            } finally {
                ctx.close();
            }
        } catch (NameNotFoundException e) {
            return fallback(h); // no SRV record: most servers
        } catch (Throwable t) {
            if (!toldFailure) {
                toldFailure = true;
                Log.info("net", "SRV lookup failed, connecting to the host itself: " + t);
            }
            return fallback(h);
        }
    }

    private static String[] fallback(String host) {
        return new String[] {host, Integer.toString(25565)};
    }

    /** The DNS context straight from the factory, past the JNDI builder the game installs. */
    private static DirContext open(Hashtable<String, String> env) throws NamingException {
        InitialContextFactory f = factory;
        if (f == null) {
            for (InitialContextFactory each :
                    ServiceLoader.load(
                            InitialContextFactory.class, ClassLoader.getPlatformClassLoader())) {
                if (FACTORY.equals(each.getClass().getName())) {
                    f = each;
                    break;
                }
            }
            if (f == null) {
                throw new NamingException("no DNS context factory in this runtime");
            }
            factory = f;
        }
        return (DirContext) f.getInitialContext(env);
    }

    /**
     * Whether the game's server block list (in its Netty) holds this name: the check its JNDI
     * builder made before every lookup. Without the list, nothing is blocked.
     */
    private static boolean isBlocked(String name) {
        try {
            Method m = blocked;
            if (m == null) {
                m =
                        Class.forName(
                                        "com.mojang.patchy.BlockedServers",
                                        true,
                                        ServerSrv.class.getClassLoader())
                                .getMethod("isBlockedServer", String.class);
                blocked = m;
            }
            return (Boolean) m.invoke(null, name);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return false;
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
