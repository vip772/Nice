package com.nice.mm.core.feature;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Shared source of navigation/search metadata; never stores callbacks, contexts or views. */
public final class FeatureCatalog {
    public record Entry(String id, String title, String keywords, String route) {
        public Entry {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            Objects.requireNonNull(keywords);
            Objects.requireNonNull(route);
        }
    }
    private static final List<Entry> ENTRIES = java.util.Collections.emptyList();
    private FeatureCatalog() { }
    public static List<Entry> all() { return ENTRIES; }
    public static List<Entry> search(String query) {
        String normalized = Objects.requireNonNull(query).trim().toLowerCase(Locale.ROOT);
        java.util.ArrayList<Entry> matches = new java.util.ArrayList<>();
        for (Entry entry : ENTRIES) {
            if (normalized.isEmpty() || (entry.title() + " " + entry.keywords())
                    .toLowerCase(Locale.ROOT).contains(normalized)) matches.add(entry);
        }
        return java.util.Collections.unmodifiableList(matches);
    }
}