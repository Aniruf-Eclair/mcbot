package mcbot.attention.algorithm;

import static mcbot.attention.algorithm.constant.WordGraphLimits.MAX_PENDING_WRITES;
import static mcbot.attention.exception.AttentionException.invalidWordPath;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import mcbot.attention.algorithm.domain.WordGraphOpenParam;
import mcbot.attention.exception.AttentionException;
import mcbot.common.exception.McbotExceptions;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.session.WorkspaceSession;

/** One server's word graph. Queries read only the last fully committed snapshot. */
public final class WordGraphRuntime implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(WordGraphRuntime.class.getName());

    private final WordGraphVocabulary vocabulary;
    private final WordGraphStore store;
    private final boolean writable;
    private final Object writeLock = new Object();
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(MAX_PENDING_WRITES), task -> new Thread(task, "mcbot-word-graph-writer"));
    private Map<InfoPathKey, InfoPath> custom = Map.of();
    private volatile WordGraph snapshot;
    private volatile boolean closed;

    /** Call once during server startup, after installing the current Storage binding. */
    public static WordGraphRuntime openCurrent(WordGraphOpenParam param) {
        return open(param, () -> WorkspaceSession.openCurrent(WordGraphStore.options()));
    }

    static WordGraphRuntime open(WordGraphOpenParam param, Supplier<WorkspaceSession> session) {
        return new WordGraphRuntime(new WordGraphVocabulary(param.getProviders()), session);
    }

    private WordGraphRuntime(WordGraphVocabulary vocabulary, Supplier<WorkspaceSession> session) {
        this.vocabulary = vocabulary;
        snapshot = new WordGraph(vocabulary, List.of());
        store = openStore(session);
        writable = store != null && initialize();
    }

    private static WordGraphStore openStore(Supplier<WorkspaceSession> session) {
        try {
            return WordGraphStore.open(session.get());
        } catch (WorkspaceException | AttentionException failure) {
            McbotExceptions.log(LOG, "Instance workspace unavailable for the word graph", failure);
            return null;
        }
    }

    private boolean initialize() {
        try {
            store.refreshBuiltin(vocabulary.builtinPaths());
        } catch (WorkspaceException | AttentionException failure) {
            McbotExceptions.log(LOG, "Unable to refresh the built-in word graph snapshot", failure);
        }
        try {
            var loaded = new HashMap<InfoPathKey, InfoPath>();
            for (var path : store.loadCustom()) {
                var declaration = vocabulary.validate(path);
                if (loaded.putIfAbsent(declaration.getKey(), declaration) != null) {
                    throw invalidWordPath("Repeated custom word path key " + declaration.getKey());
                }
            }
            snapshot = new WordGraph(vocabulary, loaded.values());
            custom = loaded;
            return true;
        } catch (WorkspaceException | AttentionException failure) {
            McbotExceptions.log(LOG, "Unable to load custom word paths; the snapshot was preserved", failure);
            return false;
        }
    }

    public WordGraph snapshot() {
        checkOpen();
        return snapshot;
    }

    /** Returns true only after a new custom declaration is durable and queryable. */
    public CompletionStage<Boolean> add(InfoPath path) {
        InfoPath declaration;
        try {
            declaration = vocabulary.validate(path);
        } catch (AttentionException invalid) {
            return CompletableFuture.failedFuture(invalid);
        }
        return submit(() -> {
            var previous = snapshot.path(declaration.getKey());
            if (previous.isPresent()) {
                if (previous.get().equals(declaration)) return false;
                throw invalidWordPath("Word path key already has a different declaration");
            }
            var next = new HashMap<>(custom);
            next.put(declaration.getKey(), declaration);
            commit(next);
            return true;
        });
    }

    /** Removes a custom declaration by its full key. Built-in declarations belong to the providers. */
    public CompletionStage<Boolean> remove(InfoPathKey key) {
        try {
            WordGraphVocabulary.validateKey(key);
        } catch (AttentionException invalid) {
            return CompletableFuture.failedFuture(invalid);
        }
        return submit(() -> {
            if (!custom.containsKey(key)) return false;
            var next = new HashMap<>(custom);
            next.remove(key);
            commit(next);
            return true;
        });
    }

    private void commit(Map<InfoPathKey, InfoPath> next) {
        var graph = new WordGraph(vocabulary, next.values());
        store.saveCustom(next.values());
        custom = next;
        snapshot = graph;
    }

    private CompletionStage<Boolean> submit(Supplier<Boolean> change) {
        var result = new CompletableFuture<Boolean>();
        try {
            checkWritable();
            writer.execute(() -> {
                try {
                    boolean changed;
                    synchronized (writeLock) {
                        checkOpen();
                        changed = change.get();
                    }
                    result.complete(changed);
                } catch (RuntimeException failure) {
                    result.completeExceptionally(failure);
                }
            });
        } catch (AttentionException failure) {
            result.completeExceptionally(failure);
        } catch (RejectedExecutionException failure) {
            String status = closed ? "closed" : "busy";
            result.completeExceptionally(new AttentionException("word_graph." + status,
                    "Word graph write queue is " + status, failure));
        }
        return result;
    }

    private void checkOpen() {
        if (closed) throw new AttentionException("word_graph.closed", "Word graph is closed");
    }

    private void checkWritable() {
        checkOpen();
        if (!writable) throw new AttentionException("word_graph.read_only", "Word graph is read-only");
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        writer.shutdown();
        synchronized (writeLock) {
            if (store != null) store.close();
        }
    }
}
