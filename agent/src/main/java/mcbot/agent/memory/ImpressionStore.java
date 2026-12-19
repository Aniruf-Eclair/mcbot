package mcbot.agent.memory;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.List;
import java.util.LinkedHashMap;
import mcbot.agent.memory.constant.ImpressionLimits;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.storage.ChatFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Disposable, bounded projection beside the immutable transcript and archive.
 */
public final class ImpressionStore {
    private static final Logger LOG = LoggerFactory.getLogger(ImpressionStore.class);
    private final ChatFiles files;
    private final ImpressionIndex index = new ImpressionIndex();

    public ImpressionStore(ChatFiles files) {
        this.files = files;
    }

    public ImpressionIndex index() {
        return index;
    }

    public void restore() {
        index.replaceAll(List.of());
        try {
            String json = files.impressions();
            for (MemoryImpression row : MemoryImpressions.decodeIndex(json)) {
                // A cached fact is never authority after a restart. Verification is a separate read.
                if (row.getUsageMode() == UsageMode.FACT) row = row.withUsageMode(UsageMode.REQUIRES_VERIFICATION);
                if (!index.put(row)) LOG.warn("Agent skipped invalid memory impression on restore");
            }
        } catch (NoSuchFileException missing) {
            // First session without impressions.
        } catch (IOException | RuntimeException invalid) {
            LOG.warn("Agent memory impression restore skipped invalid file");
        }
    }

    public void save() throws IOException {
        List<MemoryImpression> rows = index.all();
        String json = MemoryImpressions.encodeIndex(rows);
        if (!MemoryImpressions.fitsStorage(json)) {
            throw new IOException("Memory impression index exceeds storage limit");
        }
        files.saveImpressions(json);
    }

    public boolean remember(MemoryImpression impression) throws IOException {
        if (!MemoryImpressions.valid(impression)) return false;
        merge(List.of(impression));
        return true;
    }

    /** Publish one batch, keeping the previous in-memory view if the atomic file write fails. */
    void merge(List<MemoryImpression> additions) throws IOException {
        var fresh = additions.stream().filter(MemoryImpressions::valid)
                .filter(row -> !row.equals(index.get(row.getImpressionId()))).toList();
        if (fresh.isEmpty()) return;
        var next = new LinkedHashMap<String, MemoryImpression>();
        for (var row : index.all()) next.put(row.getImpressionId(), row);
        for (var row : fresh) {
            next.remove(row.getImpressionId());
            next.put(row.getImpressionId(), row);
        }
        var rows = List.copyOf(next.values());
        rows = rows.subList(Math.max(0, rows.size() - ImpressionLimits.MAX_IMPRESSIONS), rows.size());
        String json = MemoryImpressions.encodeIndex(rows);
        while (!MemoryImpressions.fitsStorage(json)) {
            rows = rows.subList(Math.max(1, rows.size() / 8), rows.size());
            json = MemoryImpressions.encodeIndex(rows);
        }
        files.saveImpressions(json);
        index.replaceAll(rows);
    }
}