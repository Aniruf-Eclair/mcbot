package mcbot.attention.algorithm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;
import mcbot.attention.algorithm.domain.WordLabelQueryParam;
import mcbot.attention.algorithm.domain.WordPathQueryParam;
import mcbot.attention.exception.AttentionException;
import mcbot.common.information.InfoPathProvider;
import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;
import org.junit.Test;

public class WordGraphTest {
    @Test
    public void sharedTopologyKeepsEachDeclarationAndNeverJoinsPaths() {
        var vocab = new WordGraphVocabulary(List.of());
        var first = vocab.validate(path("behavior", "route", "method:movement", "param:destination", "param:position"));
        var second = vocab.validate(path("other", "route", "method:movement", "param:destination"));
        var reverse = vocab.validate(path("other", "return", "param:position", "method:movement"));
        var onward = vocab.validate(path("other", "area", "param:position", "param:area"));
        var graph = new WordGraph(vocab, List.of(first, second, reverse, onward));
        var move = new WordLabelQueryParam("method:movement");
        var destination = new WordLabelQueryParam("param:destination");
        var outgoing = graph.outgoing(move);
        assertEquals(1, outgoing.size());
        assertEquals(outgoing, graph.incoming(destination));
        assertEquals(List.of(first.getKey(), second.getKey()), outgoing.get(0).getPaths());
        assertEquals(first, graph.path(first.getKey()).orElseThrow());
        assertEquals(List.of(first, second), graph.startingWith(query("method:movement", "param:destination")));
        assertEquals(List.of(first), graph.endingWith(query("param:destination", "param:position")));
        assertEquals(List.of(reverse), graph.endingWith(query("method:movement")));
        assertTrue(graph.startingWith(query("method:movement", "param:destination", "param:position", "param:area")).isEmpty());
        assertTrue(graph.endingWith(query("param:position", "param:destination")).isEmpty());
        assertThrows(AttentionException.class,
                () -> vocab.validate(path("other", "loop", "method:movement", "param:position", "method:movement")));
        assertThrows(AttentionException.class,
                () -> vocab.validate(path("other", "world_data", "minecraft:overworld")));
    }

    @Test
    public void providersCanDefineTheSameWordInDifferentNamespaces() {
        var vocab = new WordGraphVocabulary(List.of(provider("first"), provider("second")));
        var graph = new WordGraph(vocab, List.of());
        assertEquals("first:tool", graph.label(new WordLabelQueryParam("first:tool")).orElseThrow().getId());
        assertEquals("second:tool", graph.label(new WordLabelQueryParam("second:tool")).orElseThrow().getId());
        assertEquals(List.of(path("first", "tool", "first:tool")), graph.startingWith(query("first:tool")));
        assertEquals(List.of(path("second", "tool", "second:tool")), graph.endingWith(query("second:tool")));
        assertTrue(graph.outgoing(new WordLabelQueryParam("first:tool")).isEmpty());
        assertThrows(AttentionException.class, () -> new WordGraphVocabulary(List.of(provider("method"))));
        assertThrows(AttentionException.class,
                () -> new WordGraphVocabulary(List.of(provider("first"), provider("first"))));
    }

    static InfoPath path(String source, String id, String... labels) {
        return new InfoPath(new InfoPathKey(source, id), List.of(labels));
    }

    private static WordPathQueryParam query(String... labels) {
        return new WordPathQueryParam(List.of(labels));
    }

    private static InfoPathProvider provider(String namespace) {
        return new InfoPathProvider() {
            @Override public String namespace() { return namespace; }

            @Override public List<InfoLabel> labels() {
                return List.of(new InfoLabel(namespace + ":tool", "Tool", "工具"));
            }

            @Override public List<InfoPath> paths() {
                return List.of(path(namespace, "tool", namespace + ":tool"));
            }
        };
    }
}
