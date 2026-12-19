package mcbot.agent.context.mapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.function.BooleanSupplier;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.domain.ChatConfigRaw;
import mcbot.agent.exception.AgentException;
import mcbot.common.config.ConfigSnapshot;
import mcbot.common.json.table.mapper.AbstractJsonTableMapper;
import mcbot.common.json.table.mapper.JsonTableMappers;
import mcbot.common.json.table.mapper.JsonTableNames;
import mcbot.common.json.table.query.JsonQuery;

/** One instance row, independent of both the provider catalog and the save's transcript. */
public final class ChatConfigMapper extends AbstractJsonTableMapper<ChatConfigRaw> {
    private static final String INSTANCE_ID = "minecraft";
    private final Path dataDirectory;

    public ChatConfigMapper(Path dataDirectory) {
        super(ChatConfigRaw.class, dataDirectory);
        this.dataDirectory = dataDirectory;
    }

    public void initializeIfMissing() {
        synchronized (delegate()) {
            JsonTableMappers.createIfMissing(ChatConfigRaw.class, dataDirectory, row(null, ChatConfig.DEFAULTS));
        }
    }

    /** Reading a partial table never backfills it. Malformed files remain available for repair. */
    public ConfigSnapshot load() {
        return snapshot(current());
    }

    public ConfigSnapshot save(ConfigSnapshot expected, Map<String, Integer> changes, BooleanSupplier active) {
        // All editors of this table share the same delegate, including those bound to different worlds.
        synchronized (delegate()) {
            var existing = current();
            var current = snapshot(existing);
            if (!current.equals(expected)) throw AgentException.invalidArgument("配置已更改，请重新打开设置。");
            var saved = ChatConfig.REGISTRY.edit(current, changes);
            ChatConfig.validate(saved);
            if (!active.getAsBoolean()) throw AgentException.invalidArgument("设置已关闭。");
            if (existing == null) insert(row(null, saved));
            else if (!saved.equals(current)) update(row(existing, saved));
            return saved;
        }
    }

    private ChatConfigRaw current() {
        var rows = query(new JsonQuery());
        if (rows.isEmpty() && Files.notExists(dataDirectory.resolve(JsonTableNames.fileNameFor(ChatConfigRaw.class))))
            return null;
        if (rows.size() != 1 || !INSTANCE_ID.equals(rows.get(0).getId()))
            throw AgentException.invalidArgument("上下文配置表需要一条有效的实例记录。");
        return rows.get(0);
    }

    private static ConfigSnapshot snapshot(ChatConfigRaw row) {
        if (row == null) return ChatConfig.DEFAULTS;
        var config = ChatConfig.REGISTRY.snapshot(row.getValues());
        ChatConfig.validate(config);
        return config;
    }

    private static ChatConfigRaw row(ChatConfigRaw existing, ConfigSnapshot saved) {
        var row = existing == null ? new ChatConfigRaw() : existing;
        row.setId(INSTANCE_ID);
        long now = Instant.now().getEpochSecond();
        if (row.getCreated_at() == null) row.setCreated_at(now);
        row.setUpdated_at(now);
        row.setValues(saved.getValues());
        return row;
    }
}
