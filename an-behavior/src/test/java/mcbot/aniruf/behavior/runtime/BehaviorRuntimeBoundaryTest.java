package mcbot.aniruf.behavior.runtime;

import static org.junit.Assert.fail;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.Test;

public class BehaviorRuntimeBoundaryTest {
    private static final Set<String> FORBIDDEN = Set.of(
            "mcbot/aniruf/behavior/move",
            "mcbot/aniruf/behavior/look",
            "mcbot/aniruf/navigation",
            "mcbot/aniruf/perception",
            "mcbot/aniruf/query");

    @Test public void runtimeSourcesStayFreeOfGameplayPackages() throws IOException {
        Path root = Path.of("src/main/java/mcbot/aniruf/behavior/runtime");
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".java")).forEach(file -> {
                try {
                    String text = Files.readString(file);
                    for (String forbidden : FORBIDDEN) {
                        String dotted = forbidden.replace('/', '.');
                        if (text.contains(dotted)) {
                            fail(file + " references forbidden package " + dotted);
                        }
                    }
                } catch (IOException error) {
                    throw new AssertionError(error);
                }
            });
        }
    }

    @Test public void runtimeBytecodeStaysFreeOfGameplayPackages() throws IOException {
        Path root = Path.of("build/classes/java/main/mcbot/aniruf/behavior/runtime");
        if (!Files.isDirectory(root)) {
            fail("Compile main sources before running boundary test: missing " + root);
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".class")).forEach(file -> {
                try {
                    scanClassBytes(file);
                    scanReflection(file);
                } catch (IOException error) {
                    throw new AssertionError(error);
                }
            });
        }
    }

    private static void scanClassBytes(Path file) throws IOException {
        String pool = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
        for (String forbidden : FORBIDDEN) {
            if (pool.contains(forbidden)) {
                fail(file + " constant pool references forbidden package " + forbidden);
            }
        }
    }

    private static void scanReflection(Path file) throws IOException {
        Path classesRoot = Path.of("build/classes/java/main");
        String relative = classesRoot.relativize(file).toString();
        String name = relative.substring(0, relative.length() - ".class".length()).replace('/', '.');
        try {
            Class<?> type = Class.forName(name);
            for (Field field : type.getDeclaredFields()) {
                rejectType(file, field.getType().getName());
            }
            for (Method method : type.getDeclaredMethods()) {
                rejectType(file, method.getReturnType().getName());
                for (Class<?> param : method.getParameterTypes()) {
                    rejectType(file, param.getName());
                }
            }
        } catch (ClassNotFoundException missing) {
            fail("Missing compiled type for " + name + " from " + file);
        }
    }

    private static void rejectType(Path file, String typeName) {
        for (String forbidden : FORBIDDEN) {
            String dotted = forbidden.replace('/', '.');
            if (typeName.startsWith(dotted)) {
                fail(file + " references forbidden package " + dotted + " via " + typeName);
            }
        }
    }
}