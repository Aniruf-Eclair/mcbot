package mcbot.agent.catalog.mapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.function.BooleanSupplier;
import mcbot.agent.catalog.AgentCatalogCodec;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.AgentCatalogMerge;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.domain.AgentCatalogRaw;
import mcbot.agent.exception.AgentException;
import mcbot.common.json.table.mapper.AbstractJsonTableMapper;
import mcbot.common.json.table.mapper.JsonTableMappers;

/** One catalog per instance. Pass the instance JSON table directory directly. */
public final class AgentCatalogMapper extends AbstractJsonTableMapper<AgentCatalogRaw> {
    private static final String INSTANCE_ID = "minecraft";
    private final Path dataDirectory;

    public AgentCatalogMapper(Path dataDirectory) {
        super(AgentCatalogRaw.class, dataDirectory);
        this.dataDirectory = dataDirectory;
    }

    /** Explicit first activation only. Ordinary reads remain side-effect free. */
    public void initializeIfMissing() {
        synchronized (delegate()) {
            var row = AgentCatalogCodec.toRow(INSTANCE_ID, AgentCatalogDocuments.empty());
            long now = Instant.now().getEpochSecond();
            row.setCreated_at(now);
            row.setUpdated_at(now);
            JsonTableMappers.createIfMissing(AgentCatalogRaw.class, dataDirectory, row);
        }
    }

    public AgentCatalogDocument load() {
        return stored(selectById(INSTANCE_ID));
    }

    public AgentCatalogDocument save(AgentCatalogDocument catalog) {
        synchronized (delegate()) {
            return persist(catalog, selectById(INSTANCE_ID) != null);
        }
    }

    public AgentCatalogDocument mergeAndSave(AgentCatalogDocument overlay) {
        return mergeAndSave(overlay, null);
    }

    /** A settings editor supplies the snapshot it opened. Unix-second timestamps alone can miss edits. */
    public AgentCatalogDocument mergeAndSave(AgentCatalogDocument overlay, AgentCatalogDocument expected) {
        return mergeAndSave(overlay, expected, () -> true);
    }

    public AgentCatalogDocument mergeAndSave(AgentCatalogDocument overlay, AgentCatalogDocument expected,
                                             BooleanSupplier active) {
        // JsonTableMappers shares this delegate across mappers for the same type and directory.
        synchronized (delegate()) {
            AgentCatalogRaw existing = selectById(INSTANCE_ID);
            AgentCatalogDocument current = stored(existing);
            if (expected != null && !expected.equals(current)) {
                throw AgentException.invalidArgument("配置已更改，请重新打开设置。");
            }
            if (!active.getAsBoolean()) throw AgentException.invalidArgument("设置已关闭。");
            return persist(AgentCatalogMerge.mergeSave(current, overlay), existing != null);
        }
    }

    private static AgentCatalogDocument stored(AgentCatalogRaw row) {
        return row == null ? AgentCatalogDocuments.empty()
                : AgentCatalogMerge.normalizeStored(AgentCatalogCodec.fromRow(row));
    }

    private AgentCatalogDocument persist(AgentCatalogDocument catalog, boolean exists) {
        if (catalog == null) {
            throw AgentException.invalidArgument("catalog 不能为空");
        }
        AgentCatalogDocument saved = AgentCatalogDocuments.withUpdatedAt(
                AgentCatalogMerge.normalizeStored(catalog), Instant.now().getEpochSecond());
        AgentCatalogRaw row = AgentCatalogCodec.toRow(INSTANCE_ID, saved);
        long epochSeconds = saved.getUpdatedAt();
        row.setUpdated_at(epochSeconds);
        if (exists) {
            AgentCatalogRaw existing = selectById(INSTANCE_ID);
            Long created = existing != null ? existing.getCreated_at() : null;
            row.setCreated_at(created != null ? created : epochSeconds);
            update(row);
        } else {
            if (row.getCreated_at() == null) {
                row.setCreated_at(epochSeconds);
            }
            insert(row);
        }
        return saved;
    }
}
