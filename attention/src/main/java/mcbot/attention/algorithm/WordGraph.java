package mcbot.attention.algorithm;

import static mcbot.attention.algorithm.WordGraphVocabulary.BY_PATH_KEY;
import static mcbot.attention.algorithm.constant.WordGraphLimits.MAX_LABELS_PER_PATH;
import static mcbot.attention.algorithm.constant.WordGraphLimits.MAX_PATHS;
import static mcbot.attention.exception.AttentionException.invalidWordPath;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mcbot.attention.algorithm.domain.WordGraphEdge;
import mcbot.attention.algorithm.domain.WordLabelQueryParam;
import mcbot.attention.algorithm.domain.WordPathQueryParam;
import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;

/** A read-only snapshot of the declared paths and their shared topology. */
public final class WordGraph {
    private final WordGraphVocabulary vocabulary;
    private final Map<InfoPathKey, InfoPath> paths = new HashMap<>();
    private final Map<String, Node> nodes = new HashMap<>();

    WordGraph(WordGraphVocabulary vocabulary, Collection<InfoPath> custom) {
        this.vocabulary = vocabulary;
        var declarations = new ArrayList<>(vocabulary.builtinPaths());
        if (custom.size() > MAX_PATHS - declarations.size()) {
            throw invalidWordPath("Too many word paths");
        }
        declarations.addAll(custom);
        declarations.stream().sorted(BY_PATH_KEY).forEach(this::index);
    }

    private void index(InfoPath path) {
        if (paths.putIfAbsent(path.getKey(), path) != null) {
            throw invalidWordPath("Repeated word path key " + path.getKey());
        }
        var labels = path.getLabels();
        Node previous = node(labels.get(0));
        previous.starts.add(path);
        for (int i = 1; i < labels.size(); i++) {
            Node current = node(labels.get(i));
            Edge edge = previous.outgoing.get(current);
            if (edge == null) {
                edge = new Edge(previous, current);
                previous.outgoing.put(current, edge);
                current.incoming.put(previous, edge);
            }
            edge.paths.add(path.getKey());
            previous = current;
        }
        previous.ends.add(path);
    }

    private Node node(String id) {
        return nodes.computeIfAbsent(id, Node::new);
    }

    public Optional<InfoLabel> label(WordLabelQueryParam query) {
        return Optional.ofNullable(vocabulary.label(query.getLabelId()));
    }

    public Optional<InfoPath> path(InfoPathKey key) {
        return Optional.ofNullable(paths.get(key));
    }

    public List<WordGraphEdge> outgoing(WordLabelQueryParam query) {
        Node node = nodes.get(query.getLabelId());
        return node == null ? List.of() : node.outgoing.values().stream().map(Edge::view).toList();
    }

    public List<WordGraphEdge> incoming(WordLabelQueryParam query) {
        Node node = nodes.get(query.getLabelId());
        return node == null ? List.of() : node.incoming.values().stream().map(Edge::view).toList();
    }

    public List<InfoPath> startingWith(WordPathQueryParam query) {
        var prefix = query.getLabels();
        if (!validQuery(prefix)) return List.of();
        Node node = nodes.get(prefix.get(0));
        return node == null ? List.of() : node.starts.stream()
                .filter(path -> matches(path.getLabels(), prefix, 0)).toList();
    }

    public List<InfoPath> endingWith(WordPathQueryParam query) {
        var suffix = query.getLabels();
        if (!validQuery(suffix)) return List.of();
        Node node = nodes.get(suffix.get(suffix.size() - 1));
        return node == null ? List.of() : node.ends.stream()
                .filter(path -> matches(path.getLabels(), suffix, path.getLabels().size() - suffix.size())).toList();
    }

    private static boolean validQuery(List<String> labels) {
        return labels != null && !labels.isEmpty() && labels.size() <= MAX_LABELS_PER_PATH;
    }

    private static boolean matches(List<String> labels, List<String> query, int offset) {
        return offset >= 0 && offset + query.size() <= labels.size()
                && labels.subList(offset, offset + query.size()).equals(query);
    }

    private static final class Node {
        private final String label;
        private final List<InfoPath> starts = new ArrayList<>();
        private final List<InfoPath> ends = new ArrayList<>();
        private final Map<Node, Edge> outgoing = new LinkedHashMap<>();
        private final Map<Node, Edge> incoming = new LinkedHashMap<>();

        private Node(String label) {
            this.label = label;
        }
    }

    private static final class Edge {
        private final Node from;
        private final Node to;
        private final List<InfoPathKey> paths = new ArrayList<>();

        private Edge(Node from, Node to) {
            this.from = from;
            this.to = to;
        }

        private WordGraphEdge view() {
            return new WordGraphEdge(from.label, to.label, List.copyOf(paths));
        }
    }
}
