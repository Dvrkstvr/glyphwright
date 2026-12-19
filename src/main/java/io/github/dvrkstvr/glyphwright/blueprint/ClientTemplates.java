// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import java.util.List;

/** The local player's template list, as last sent by the server. Plain data, safe to load on a server. */
public final class ClientTemplates {
    private static List<String> names = List.of();
    private static List<Integer> sizes = List.of();
    private static int version;

    private ClientTemplates() {}

    public static void set(List<String> newNames, List<Integer> newSizes) {
        names = List.copyOf(newNames);
        sizes = List.copyOf(newSizes);
        version++;
    }

    public static List<String> names() {
        return names;
    }

    public static int size(int index) {
        return index >= 0 && index < sizes.size() ? sizes.get(index) : 0;
    }

    public static int version() {
        return version;
    }
}
