package com.nice.mm.core.host;
import java.util.List;
/** Narrow, versioned query; all fields participate in cache identity. */
public record DexQuery(String id, int revision, List<String> anchors, String owner,
                       String returns, List<String> parameters, int modifiers) {
    public DexQuery {
        anchors = List.copyOf(anchors); parameters = List.copyOf(parameters);
        if (id == null || !id.matches("[a-z][a-z0-9_.]{0,95}") || revision < 1 ||
                anchors.isEmpty() || anchors.size() > 8 || parameters.size() > 32 ||
                owner == null || owner.length() > 256 || returns == null || returns.isBlank() || returns.length() > 256 ||
                anchors.stream().anyMatch(s -> s.isBlank() || s.length() > 256) ||
                parameters.stream().anyMatch(s -> s.isBlank() || s.length() > 256))
            throw new IllegalArgumentException("Invalid bounded DEX query");
    }
}
