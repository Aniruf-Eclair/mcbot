package mcbot.aniruf.experience.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.common.exception.McbotExceptions;
import mcbot.aniruf.experience.catalog.constant.CatalogLimits;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.domain.TopicResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

public final class ExperienceCatalog {

    private static final System.Logger LOG = System.getLogger(ExperienceCatalog.class.getName());

    private final boolean manifestHealthy;
    @InfoParam(ParamTag.COLLECTION)
    private final List<String> topicOrder;
    @InfoParam(ParamTag.COLLECTION)
    private final Map<String, String> noteTexts;
    @InfoParam(ParamTag.COLLECTION)
    private final Map<String, Boolean> listedTopics;

    private ExperienceCatalog(
            boolean manifestHealthy,
            @InfoParam(ParamTag.COLLECTION) List<String> topicOrder,
            @InfoParam(ParamTag.COLLECTION) Map<String, String> noteTexts,
            @InfoParam(ParamTag.COLLECTION) Map<String, Boolean> listedTopics) {
        this.manifestHealthy = manifestHealthy;
        this.topicOrder = topicOrder;
        this.noteTexts = noteTexts;
        this.listedTopics = listedTopics;
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    public static ExperienceCatalog load(ClassLoader loader) {
        ManifestLoad manifest = loadManifest(loader);
        if (!manifest.isHealthy()) {
            return new ExperienceCatalog(false, List.of(), Map.of(), Map.of());
        }
        Map<String, String> texts = new LinkedHashMap<>();
        Map<String, Boolean> listed = new LinkedHashMap<>();
        for (String topic : manifest.getTopicIds()) {
            listed.put(topic, Boolean.TRUE);
            NoteLoad note = loadNote(loader, topic);
            if (note.isHealthy()) {
                texts.put(topic, note.getText());
            }
        }
        return new ExperienceCatalog(true, List.copyOf(manifest.getTopicIds()), Map.copyOf(texts), Map.copyOf(listed));
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    public List<String> topics() {
        if (!manifestHealthy) {
            return List.of();
        }
        return Collections.unmodifiableList(topicOrder);
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.OBSERVATION})
    public TopicResult read(@InfoParam(ParamTag.GOAL) TopicParam param) {
        if (param == null || param.getTopic() == null || !isValidTopicId(param.getTopic())) {
            return new TopicResult(TopicStatus.INVALID_TOPIC, null, null);
        }
        String topic = param.getTopic();
        if (!manifestHealthy) {
            return new TopicResult(TopicStatus.UNAVAILABLE, topic, null);
        }
        if (!listedTopics.containsKey(topic)) {
            return new TopicResult(TopicStatus.NOT_FOUND, topic, null);
        }
        String text = noteTexts.get(topic);
        if (text == null) {
            return new TopicResult(TopicStatus.UNAVAILABLE, topic, null);
        }
        return new TopicResult(TopicStatus.FOUND, topic, text);
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.ASSESSMENT})
    private static boolean isValidTopicId(@InfoParam(ParamTag.NAME) String topic) {
        return CatalogLimits.TOPIC_ID.matcher(topic).matches();
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static ManifestLoad loadManifest(ClassLoader loader) {
        ByteLoad bytes = readUniqueResource(loader, CatalogLimits.TOPICS_RESOURCE, CatalogLimits.MAX_MANIFEST_BYTES);
        if (!bytes.isHealthy()) {
            reportIssue(CatalogLimits.TOPICS_RESOURCE, "manifest unreadable or oversize");
            return ManifestLoad.failed();
        }
        String raw;
        try {
            raw = decodeUtf8Strict(bytes.getData());
        } catch (CharacterCodingException error) {
            reportIssue(CatalogLimits.TOPICS_RESOURCE, error);
            return ManifestLoad.failed();
        }
        List<String> ids = new ArrayList<>();
        String previous = null;
        int start = 0;
        int length = raw.length();
        while (start <= length) {
            int end = raw.indexOf('\n', start);
            String line;
            if (end < 0) {
                line = raw.substring(start);
                start = length + 1;
            } else {
                line = raw.substring(start, end);
                start = end + 1;
            }
            if (line.isEmpty()) {
                if (start <= length) {
                    reportIssue(CatalogLimits.TOPICS_RESOURCE, "empty manifest line");
                    return ManifestLoad.failed();
                }
                continue;
            }
            if (!isValidTopicId(line)) {
                reportIssue(CatalogLimits.TOPICS_RESOURCE, "illegal topic id in manifest: " + line);
                return ManifestLoad.failed();
            }
            if (previous != null && previous.compareTo(line) >= 0) {
                reportIssue(CatalogLimits.TOPICS_RESOURCE, "manifest not ascending");
                return ManifestLoad.failed();
            }
            previous = line;
            ids.add(line);
        }
        if (ids.size() < CatalogLimits.MIN_TOPIC_COUNT || ids.size() > CatalogLimits.MAX_TOPIC_COUNT) {
            reportIssue(CatalogLimits.TOPICS_RESOURCE, "manifest topic count out of range");
            return ManifestLoad.failed();
        }
        return ManifestLoad.ok(List.copyOf(ids));
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static NoteLoad loadNote(ClassLoader loader, @InfoParam(ParamTag.NAME) String topic) {
        String resource = CatalogLimits.NOTES_PREFIX + topic + ".md";
        ByteLoad bytes = readUniqueResource(loader, resource, CatalogLimits.MAX_NOTE_BYTES);
        if (!bytes.isHealthy()) {
            reportIssue(resource, "note unreadable, duplicate, oversize, or missing");
            return NoteLoad.failed();
        }
        String text;
        try {
            text = decodeUtf8Strict(bytes.getData());
        } catch (CharacterCodingException error) {
            reportIssue(resource, error);
            return NoteLoad.failed();
        }
        String stripped = text.strip();
        if (stripped.isEmpty()) {
            reportIssue(resource, "note empty after strip");
            return NoteLoad.failed();
        }
        return NoteLoad.ok(stripped);
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.OBSERVATION})
    private static ByteLoad readUniqueResource(ClassLoader loader,
            @InfoParam(ParamTag.NAME) String name,
            @InfoParam(ParamTag.CONSTRAINT) int maxBytes) {
        URL url;
        try {
            url = singleResourceUrl(loader, name);
        } catch (IOException error) {
            reportIssue(name, error);
            return ByteLoad.failed();
        }
        if (url == null) {
            return ByteLoad.failed();
        }
        try (InputStream stream = url.openStream()) {
            byte[] data = stream.readNBytes(maxBytes + 1);
            if (data.length > maxBytes) {
                return ByteLoad.failed();
            }
            return ByteLoad.ok(data);
        } catch (IOException error) {
            reportIssue(name, error);
            return ByteLoad.failed();
        }
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static URL singleResourceUrl(ClassLoader loader, @InfoParam(ParamTag.NAME) String name) throws IOException {
        Enumeration<URL> urls = loader.getResources(name);
        URL found = null;
        while (urls.hasMoreElements()) {
            if (found != null) {
                reportIssue(name, "duplicate classpath resource");
                return null;
            }
            found = urls.nextElement();
        }
        return found;
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static String decodeUtf8Strict(byte[] data) throws CharacterCodingException {
        var decoder = StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(data)).toString();
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static void reportIssue(@InfoParam(ParamTag.REFERENCE) String resourceId,
            @InfoParam(ParamTag.DETAIL) String detail) {
        McbotExceptions.log(LOG, "experience catalog resource " + resourceId + ": " + detail, null);
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static void reportIssue(@InfoParam(ParamTag.REFERENCE) String resourceId, Throwable error) {
        McbotExceptions.log(
                LOG,
                "experience catalog resource " + resourceId + ": " + error.getClass().getName(),
                error);
    }

    private static final class ManifestLoad {
        private final boolean healthy;
        @InfoParam(ParamTag.COLLECTION)
        private final List<String> topicIds;

        private ManifestLoad(boolean healthy, @InfoParam(ParamTag.COLLECTION) List<String> topicIds) {
            this.healthy = healthy;
            this.topicIds = topicIds;
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        static ManifestLoad ok(@InfoParam(ParamTag.COLLECTION) List<String> topicIds) {
            return new ManifestLoad(true, topicIds);
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.OUTCOME})
        static ManifestLoad failed() {
            return new ManifestLoad(false, List.of());
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        boolean isHealthy() {
            return healthy;
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        List<String> getTopicIds() {
            return topicIds;
        }
    }

    private static final class NoteLoad {
        private final boolean healthy;
        @InfoParam(ParamTag.DETAIL)
        private final String text;

        private NoteLoad(boolean healthy, @InfoParam(ParamTag.DETAIL) String text) {
            this.healthy = healthy;
            this.text = text;
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        static NoteLoad ok(@InfoParam(ParamTag.DETAIL) String text) {
            return new NoteLoad(true, text);
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.OUTCOME})
        static NoteLoad failed() {
            return new NoteLoad(false, null);
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        boolean isHealthy() {
            return healthy;
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        String getText() {
            return text;
        }
    }

    private static final class ByteLoad {
        private final boolean healthy;
        private final byte[] data;

        private ByteLoad(boolean healthy, byte[] data) {
            this.healthy = healthy;
            this.data = data;
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        static ByteLoad ok(byte[] data) {
            return new ByteLoad(true, data);
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.OUTCOME})
        static ByteLoad failed() {
            return new ByteLoad(false, new byte[0]);
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        boolean isHealthy() {
            return healthy;
        }

        @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
        byte[] getData() {
            return data;
        }
    }
}