package mcbot.attention.algorithm;

import static mcbot.attention.algorithm.WordGraphVocabulary.BY_PATH_KEY;
import static mcbot.attention.algorithm.constant.WordGraphLimits.MAX_LABELS_PER_PATH;
import static mcbot.attention.algorithm.constant.WordGraphLimits.MAX_PATHS;
import static mcbot.workspace.enums.WorkspaceScope.INSTANCE;
import static mcbot.workspace.file.WorkspaceFiles.MAX_FILE_BYTES;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.attention.exception.AttentionException;
import mcbot.common.compat.ToolJson;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.PrivateWorkspaceFiles;
import mcbot.workspace.file.domain.ReadRangeParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import mcbot.workspace.session.WorkspaceSession;

final class WordGraphStore implements AutoCloseable {
    static final String OWNER = "attention";
    static final String ROOT = "/attention";
    static final String BUILTIN = ROOT + "/builtin-paths.json";
    static final String CUSTOM = ROOT + "/custom-paths.json";
    private static final int VERSION = 1;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> SNAPSHOT_FIELDS = Set.of("version", "paths");
    private static final Set<String> PATH_FIELDS = Set.of("source", "pathId", "labels");

    private final WorkspaceSession session;
    private final PrivateWorkspaceFiles files;

    static WorkspaceOptions options() {
        return new WorkspaceOptions(Map.of(), List.of(new MountSpec(ROOT, INSTANCE, OWNER, OWNER, Map.of())));
    }

    static WordGraphStore open(WorkspaceSession session) {
        try {
            var files = session.moduleFiles(OWNER);
            if (files.stat(ROOT).getSource() != INSTANCE) {
                throw new AttentionException("word_graph.storage", "The instance word graph mount is unavailable");
            }
            return new WordGraphStore(session, files);
        } catch (RuntimeException | Error failure) {
            session.close();
            throw failure;
        }
    }

    private WordGraphStore(WorkspaceSession session, PrivateWorkspaceFiles files) {
        this.session = session;
        this.files = files;
    }

    void refreshBuiltin(List<InfoPath> paths) {
        var content = encode(paths);
        String existing;
        try {
            existing = read(BUILTIN);
        } catch (AttentionException invalid) {
            existing = null; // The built-in snapshot is regenerated from code.
        }
        if (!content.equals(existing)) files.write(new WriteParam(BUILTIN, content));
    }

    List<InfoPath> loadCustom() {
        String raw = read(CUSTOM);
        return raw == null ? List.of() : decode(raw);
    }

    void saveCustom(Collection<InfoPath> paths) {
        files.write(new WriteParam(CUSTOM, encode(paths)));
    }

    private String read(String path) {
        long size;
        try {
            var stat = files.stat(path);
            if (stat.getSource() != INSTANCE || stat.isDirectory() || stat.getSize() > MAX_FILE_BYTES) {
                throw invalidSnapshot("Invalid word graph snapshot file");
            }
            size = stat.getSize();
        } catch (WorkspaceException failure) {
            if (failure.getCode().equals("workspace.missing")) return null;
            throw failure;
        }
        byte[] bytes = files.readRange(new ReadRangeParam(path, 0L, (int) Math.min(MAX_FILE_BYTES, size + 1)));
        if (bytes.length != size) throw invalidSnapshot("Word graph snapshot size changed during read");
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException failure) {
            throw new AttentionException("word_graph.snapshot", "Word graph snapshot is not valid UTF-8", failure);
        }
    }

    private static List<InfoPath> decode(String raw) {
        var root = ToolJson.readObject(raw, (message, cause) ->
                new AttentionException("word_graph.snapshot", "Invalid word graph snapshot JSON", cause));
        if (!root.keySet().equals(SNAPSHOT_FIELDS) || !Integer.toString(VERSION).equals(root.get("version").toString())
                || !root.get("paths").isJsonArray()) {
            throw invalidSnapshot("Invalid or unsupported word graph snapshot");
        }
        var entries = root.getAsJsonArray("paths");
        if (entries.size() > MAX_PATHS) throw invalidSnapshot("Word graph snapshot contains too many paths");
        var paths = new ArrayList<InfoPath>(entries.size());
        for (var value : entries) {
            if (!(value instanceof JsonObject entry) || !entry.keySet().equals(PATH_FIELDS)
                    || !entry.get("labels").isJsonArray()) {
                throw invalidSnapshot("Invalid word path in snapshot");
            }
            var ids = entry.getAsJsonArray("labels");
            if (ids.isEmpty() || ids.size() > MAX_LABELS_PER_PATH) {
                throw invalidSnapshot("Invalid word path length in snapshot");
            }
            var key = new InfoPathKey(string(entry.get("source")), string(entry.get("pathId")));
            var labels = new ArrayList<String>(ids.size());
            for (var id : ids) labels.add(string(id));
            paths.add(new InfoPath(key, labels));
        }
        return paths;
    }

    private static String string(JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw invalidSnapshot("Expected a string in word graph snapshot");
        }
        return value.getAsString();
    }

    private static String encode(Collection<InfoPath> paths) {
        var root = new JsonObject();
        root.addProperty("version", VERSION);
        var entries = new JsonArray();
        paths.stream().sorted(BY_PATH_KEY).forEach(path -> {
            var entry = new JsonObject();
            entry.addProperty("source", path.getKey().getSource());
            entry.addProperty("pathId", path.getKey().getPathId());
            var labels = new JsonArray();
            path.getLabels().forEach(labels::add);
            entry.add("labels", labels);
            entries.add(entry);
        });
        root.add("paths", entries);
        return JSON.toJson(root) + "\n";
    }

    private static AttentionException invalidSnapshot(String message) {
        return new AttentionException("word_graph.snapshot", message);
    }

    @Override
    public void close() {
        files.close();
        session.close();
    }
}
