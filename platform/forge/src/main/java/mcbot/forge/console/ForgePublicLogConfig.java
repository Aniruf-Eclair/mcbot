package mcbot.forge.console;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static mcbot.log.broadcast.constant.PublicLogConfigKeys.*;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import mcbot.forge.exception.ForgeException;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.log.broadcast.domain.PublicLogOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One world owns the configuration. Editors keep the snapshot they opened on the disk lane. */
public final class ForgePublicLogConfig {
    private static final Logger LOG = LoggerFactory.getLogger(ForgePublicLogConfig.class);
    private final Path file;
    private volatile PublicLogOptions current;

    private ForgePublicLogConfig(Path file) {
        this.file = file.toAbsolutePath().normalize();
    }

    public static ForgePublicLogConfig open(Path file) {
        var world = new ForgePublicLogConfig(file);
        try {
            world.current = read(new TomlParser().parse(world.source()));
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Public log settings unavailable ({}), disabling broadcasts", failure.getClass().getSimpleName());
            world.current = PublicLogSettings.disabled();
        }
        PublicLogSettings.update(world.current);
        return world;
    }

    public PublicLogOptions snapshot() {
        return current;
    }

    /** Pass the original snapshot by identity. Each successful apply invalidates all older editors. */
    public synchronized PublicLogOptions save(PublicLogOptions expected, PublicLogOptions changes,
                                              BooleanSupplier active) {
        checkActive(expected, active);
        try {
            String original = source();
            var config = new TomlParser().parse(original);
            if (!read(config).equals(expected)) throw changed();
            String rendered = patch(original, config, changes);
            var verified = new TomlParser().parse(rendered);
            // Fail closed on ambiguous lines (for example, a matching line inside a multiline value).
            if (!config.valueMap().equals(verified.valueMap())) throw changed();
            var updated = read(verified);
            publish(expected, updated, original, rendered, active);
            return updated;
        } catch (ForgeException rejected) {
            throw rejected;
        } catch (IOException | RuntimeException failure) {
            throw ForgeException.invalidState("无法保存当前存档的公屏日志配置。", failure);
        }
    }

    private String source() throws IOException {
        Path parent = file.getParent();
        if (!Files.isDirectory(parent.getParent(), NOFOLLOW_LINKS)
                || (!Files.notExists(parent, NOFOLLOW_LINKS) && !Files.isDirectory(parent, NOFOLLOW_LINKS))) {
            throw ForgeException.invalidState("存档配置目录不可用。");
        }
        if (Files.notExists(file, NOFOLLOW_LINKS)) return "";
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw ForgeException.invalidState("存档配置文件不可用。");
        return Files.readString(file);
    }

    private static PublicLogOptions read(CommentedConfig root) {
        var entries = root.valueMap();
        boolean legacy = !entries.containsKey(PUBLIC_LOG_ENABLED) && !entries.containsKey(PUBLIC_LOG_TOOL_CALLS)
                && !entries.containsKey(PUBLIC_LOG_ERRORS_ONLY) && flag(root, BROADCAST_STEPS);
        return new PublicLogOptions(legacy || flag(root, PUBLIC_LOG_ENABLED), flag(root, PUBLIC_LOG_ERRORS_ONLY),
                legacy || flag(root, PUBLIC_LOG_TOOL_CALLS), flag(root, PUBLIC_LOG_AGENT_ERRORS));
    }

    private static boolean flag(CommentedConfig root, String key) {
        if (root.valueMap().getOrDefault(key, false) instanceof Boolean value) return value;
        throw ForgeException.invalidState("存档日志配置项必须使用布尔值。");
    }

    private static String patch(String text, CommentedConfig config, PublicLogOptions changes) {
        text = replace(text, config, PUBLIC_LOG_AGENT_ERRORS, changes.isAgentErrors());
        text = replace(text, config, PUBLIC_LOG_TOOL_CALLS, changes.isToolCalls());
        text = replace(text, config, PUBLIC_LOG_ERRORS_ONLY, changes.isErrorsOnly());
        return replace(text, config, PUBLIC_LOG_ENABLED, changes.isEnabled());
    }

    // Prepend missing keys at the TOML root. Only edit the boolean token of existing keys.
    private static String replace(String text, CommentedConfig config, String key, boolean value) {
        Object before = config.valueMap().put(key, value);
        if (before == null) return key + " = " + value + (text.contains("\r\n") ? "\r\n" : "\n") + text;
        if (before.equals(value)) return text;
        var line = Pattern.compile("(?m)^[ \\t]*([\"']?)" + key + "\\1[ \\t]*=[ \\t]*(true|false)").matcher(text);
        if (!line.find()) throw changed();
        return text.substring(0, line.start(2)) + value + text.substring(line.end(2));
    }

    private void publish(PublicLogOptions expected, PublicLogOptions updated, String original, String rendered,
                         BooleanSupplier active) throws IOException {
        Path parent = file.getParent();
        if (Files.notExists(parent, NOFOLLOW_LINKS)) Files.createDirectory(parent);
        Path temp = Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, rendered);
            if (Files.exists(file, NOFOLLOW_LINKS)) {
                if (!Files.isWritable(file)) throw ForgeException.invalidState("存档配置文件只读。");
                if (Files.getFileAttributeView(file, PosixFileAttributeView.class, NOFOLLOW_LINKS) != null) {
                    Files.setPosixFilePermissions(temp, Files.getPosixFilePermissions(file, NOFOLLOW_LINKS));
                }
            }
            if (!original.equals(source())) throw changed();
            // Serialize only the atomic handoff with world start/stop. All reads and staging stay off tick.
            synchronized (PublicLogSettings.class) {
                checkActive(expected, active);
                Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
                current = updated;
                PublicLogSettings.update(updated);
            }
        } catch (IOException | RuntimeException failure) {
            Files.deleteIfExists(temp);
            throw failure;
        }
    }

    private void checkActive(PublicLogOptions expected, BooleanSupplier active) {
        if (!active.getAsBoolean() || current != expected || PublicLogSettings.snapshot() != expected) throw changed();
    }

    private static ForgeException changed() {
        return ForgeException.invalidState("配置已更改，请重新打开设置。");
    }
}
