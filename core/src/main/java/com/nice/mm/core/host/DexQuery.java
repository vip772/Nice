package com.nice.mm.core.host;
import java.util.List;
/** Narrow, versioned query; all fields participate in cache identity. */
public record DexQuery(String id, int revision, List<String> anchors, String owner,
                       String returns, List<String> parameters, int modifiers,
                       List<String> invokes, List<String> interfaces, List<String> fieldTypes,
                       int fieldCount, int interfaceCount, boolean exactAnchors, boolean anyParameters) {
    public DexQuery(String id, int revision, List<String> anchors, String owner,
                    String returns, List<String> parameters, int modifiers,
                    List<String> invokes, List<String> interfaces, List<String> fieldTypes,
                    int fieldCount, int interfaceCount) {
        this(id, revision, anchors, owner, returns, parameters, modifiers, invokes, interfaces,
                fieldTypes, fieldCount, interfaceCount, false, false);
    }
    /** Exact string intersection; callers validate each supported host signature before installation. */
    public static DexQuery exactMethods(String id, int revision, List<String> anchors, String returns) {
        return new DexQuery(id, revision, anchors, "", returns, List.of(), 0,
                List.of(), List.of(), List.of(), -1, -1, true, true);
    }
    /** Preserve source contains-string intersection and signature predicates in the calling feature. */
    public static DexQuery stringMethods(String id, int revision, List<String> anchors) {
        return new DexQuery(id, revision, anchors, "", "*", List.of(), 0,
                List.of(), List.of(), List.of(), -1, -1, false, true);
    }
    public DexQuery(String id, int revision, List<String> anchors, String owner,
                    String returns, List<String> parameters, int modifiers) {
        this(id, revision, anchors, owner, returns, parameters, modifiers,
                List.of(), List.of(), List.of(), -1, -1);
    }
    public DexQuery {
        anchors = List.copyOf(anchors);
        parameters = List.copyOf(parameters);
        invokes = List.copyOf(invokes);
        interfaces = List.copyOf(interfaces);
        fieldTypes = List.copyOf(fieldTypes);
        if (id == null || !id.matches("[a-z][a-z0-9_.]{0,95}") || revision < 1 ||
                anchors.size() > 8 || invokes.size() > 8 || interfaces.size() > 8 || fieldTypes.size() > 8 ||
                (anchors.isEmpty() && invokes.isEmpty() && interfaces.isEmpty() && fieldTypes.isEmpty()) ||
                (anyParameters && (anchors.isEmpty() || !parameters.isEmpty() || (!exactAnchors && anchors.size() < 2)))
                || ("*".equals(returns) && (!anyParameters || anchors.size() < 2)) ||
                parameters.size() > 32 || owner == null || owner.length() > 256 || returns == null ||
                returns.isBlank() || returns.length() > 256 || fieldCount < -1 || interfaceCount < -1 ||
                anchors.stream().anyMatch(s -> s.isBlank() || s.length() > 256) ||
                invokes.stream().anyMatch(s -> s.isBlank() || s.length() > 512) ||
                interfaces.stream().anyMatch(s -> s.isBlank() || s.length() > 256) ||
                fieldTypes.stream().anyMatch(s -> s.isBlank() || s.length() > 256) ||
                parameters.stream().anyMatch(s -> s.isBlank() || s.length() > 256))
            throw new IllegalArgumentException("Invalid bounded DEX query");
    }
}
