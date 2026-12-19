package mcbot.attention.algorithm;

import static mcbot.attention.algorithm.constant.WordGraphLimits.MAX_LABELS_PER_PATH;
import static mcbot.attention.exception.AttentionException.invalidWordPath;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import mcbot.common.information.InfoLabels;
import mcbot.common.information.InfoPathProvider;
import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;

final class WordGraphVocabulary {
    static final Comparator<InfoPath> BY_PATH_KEY = Comparator
            .comparing((InfoPath path) -> path.getKey().getSource())
            .thenComparing(path -> path.getKey().getPathId());

    private final Map<String, InfoLabel> labels;
    private final List<InfoPath> builtinPaths;

    WordGraphVocabulary(List<InfoPathProvider> providers) {
        var vocabulary = new HashMap<String, InfoLabel>();
        InfoLabels.standard().forEach(label -> vocabulary.put(label.getId(), label));
        var namespaces = new HashSet<String>();
        var declarations = new ArrayList<InfoPath>();
        for (var provider : providers) {
            var namespace = provider.namespace();
            if (!InfoLabels.isExtensionNamespace(namespace) || !namespaces.add(namespace)) {
                throw invalidWordPath("Invalid or repeated word path provider namespace");
            }
            for (var label : provider.labels()) {
                register(vocabulary, namespace, label);
            }
            for (var path : provider.paths()) {
                if (path == null || path.getKey() == null || !namespace.equals(path.getKey().getSource())) {
                    throw invalidWordPath("Word path source differs from its provider namespace");
                }
                declarations.add(path);
            }
        }
        labels = Map.copyOf(vocabulary);
        builtinPaths = declarations.stream().map(this::validate).sorted(BY_PATH_KEY).toList();
    }

    private static void register(Map<String, InfoLabel> vocabulary, String namespace, InfoLabel label) {
        String prefix = namespace + ":";
        if (label == null || label.getId() == null || !label.getId().startsWith(prefix)
                || !InfoLabels.isIdComponent(label.getId().substring(prefix.length()))
                || vocabulary.putIfAbsent(label.getId(), label) != null) {
            throw invalidWordPath("Invalid or repeated word label in " + namespace);
        }
    }

    List<InfoPath> builtinPaths() {
        return builtinPaths;
    }

    InfoLabel label(String id) {
        return id == null ? null : labels.get(id);
    }

    static void validateKey(InfoPathKey key) {
        if (key == null || !InfoLabels.isExtensionNamespace(key.getSource())
                || !InfoLabels.isIdComponent(key.getPathId())) {
            throw invalidWordPath("Invalid word path key");
        }
    }

    /** Validate and retain only IDs from the registered vocabulary. */
    InfoPath validate(InfoPath path) {
        if (path == null) throw invalidWordPath("Missing word path");
        validateKey(path.getKey());
        var ids = path.getLabels();
        if (ids == null || ids.isEmpty() || ids.size() > MAX_LABELS_PER_PATH) {
            throw invalidWordPath("Invalid word path length");
        }
        var seen = new HashSet<String>();
        var canonical = new ArrayList<String>(ids.size());
        for (String id : ids) {
            var label = label(id);
            if (label == null || !seen.add(label.getId())) {
                throw invalidWordPath("Word path contains an unknown or repeated label");
            }
            canonical.add(label.getId());
        }
        return new InfoPath(path.getKey(), List.copyOf(canonical));
    }
}
