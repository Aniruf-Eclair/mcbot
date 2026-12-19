package mcbot.mcp.skill;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import mcbot.mcp.annotation.Skill;
import mcbot.common.http.ReflectiveTool;

/** Resolves {@link Skill} paths under {@code classpath:mcbot/skills/} and loads Markdown. */
public final class SkillResources {
    public static final String ROOT = "mcbot/skills/";

    private SkillResources() {}

    /** Relative path under {@link #ROOT}, e.g. {@code player/move_to.md}. */
    public static String relativePath(Skill skill, Method method) {
        return relativePath(skill, method, skill.value());
    }

    public static String relativePath(Skill skill, Method method, String value) {
        String stem = value.isBlank()
                ? ReflectiveTool.snakeCase(method.getName())
                : value.strip();
        if (!stem.endsWith(".md")) stem += ".md";
        if (!stem.contains("/")) {
            String prefix = skill.prefix();
            if (prefix.isBlank()) throw new IllegalStateException("@Skill.prefix must be set for " + method);
            stem = prefix.endsWith("/") ? prefix + stem : prefix + "/" + stem;
        }
        return stem;
    }

    public static String classpathUri(String relativePath) {
        return ROOT + relativePath;
    }

    public static String loadMarkdown(ClassLoader loader, String relativePath) {
        String resource = classpathUri(relativePath);
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing skill resource: " + resource);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot read skill " + resource, error);
        }
    }

    /** Short text for MCP {@code tools/list} description. */
    public static String catalogDescription(String markdown) {
        for (String line : markdown.split("\n")) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty()) return trimmed;
        }
        return "";
    }

    public static String resolveCatalogDescription(ClassLoader loader, Method method, Skill skill, String description) {
        String markdown = skill == null ? null : loadMarkdown(loader, relativePath(skill, method));
        return resolveCatalogDescription(method, markdown, description);
    }

    public static String resolveCatalogDescription(Method method, String markdown, String description) {
        if (markdown != null) {
            String summary = catalogDescription(markdown);
            if (!summary.isEmpty()) return summary;
        }
        if (description != null && !description.isBlank()) return description.strip();
        throw new IllegalStateException("Tool needs @Skill or @McpTool.description: "
                + method.getDeclaringClass().getName() + "#" + method.getName());
    }
}
