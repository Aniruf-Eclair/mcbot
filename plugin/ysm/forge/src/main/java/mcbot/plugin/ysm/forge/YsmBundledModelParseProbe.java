package mcbot.plugin.ysm.forge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import net.minecraftforge.fml.ModList;

/** One-shot reflective parse probe for bundled/custom companion model bytes (server thread). */
final class YsmBundledModelParseProbe {
    private static final String YSM_PACKAGE = "com.elfmcys.yesstevemodel.";
    private static final String DESERIALIZER_CLASS = YSM_PACKAGE + "resource.YSMBinaryDeserializer";
    private static final String BUNDLED_RESOURCE =
            "/META-INF/mcbot/bundled/" + YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID;

    private YsmBundledModelParseProbe() {}

    static String probeSummary() {
        StringBuilder out = new StringBuilder();
        appendProbe(out, "custom", readCustomBytes());
        appendProbe(out, "bundled", readBundledBytes());
        return out.isEmpty()
                ? "no bundled companion model bytes available to probe"
                : out.toString();
    }

    private static void appendProbe(StringBuilder out, String label, byte[] bytes) {
        if (bytes == null) return;
        if (!out.isEmpty()) out.append("; ");
        out.append(label).append(": ").append(tryDecryptAndDeserialize(bytes));
    }

    private static byte[] readCustomBytes() {
        try {
            var path = YsmBundledModelInstall.customModelPath();
            if (!Files.exists(path)) return null;
            return Files.readAllBytes(path);
        } catch (IOException error) {
            return null;
        }
    }

    private static byte[] readBundledBytes() {
        try (InputStream in = YsmBundledModelParseProbe.class.getResourceAsStream(BUNDLED_RESOURCE)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException error) {
            return null;
        }
    }

    private static String tryDecryptAndDeserialize(byte[] raw) {
        ClassLoader ysmLoader = ysmClassLoader();
        byte[] decrypted;
        try {
            decrypted = decryptYsmFile(raw, ysmLoader);
        } catch (Throwable error) {
            return "decrypt failed: " + describe(error);
        }
        try {
            return deserializeAndSummarize(decrypted, ysmLoader);
        } catch (Throwable error) {
            return "decrypt ok len=" + decrypted.length + ", deserialize failed: " + describe(error);
        }
    }

    private static String deserializeAndSummarize(byte[] decrypted, ClassLoader ysmLoader)
            throws ReflectiveOperationException {
        Class<?> deserClass = Class.forName(DESERIALIZER_CLASS, false, ysmLoader);
        Constructor<?> ctor = deserClass.getConstructor(byte[].class);
        Object deserializer = ctor.newInstance((Object) decrypted);
        Method deserialize = deserClass.getMethod("deserializeKeepOpen");
        Method parseFooter = deserClass.getMethod("parseYSMFooter", deserialize.getReturnType());
        Method close = deserClass.getMethod("close");
        try {
            Object model = deserialize.invoke(deserializer);
            parseFooter.invoke(deserializer, model);
            String sha256 = readSha256(model);
            int format = readFormatVersion(model);
            String name = readMetadataName(model);
            String defaultTexture = readDefaultTexture(model);
            String textureKeys = readMainTextureKeys(model);
            boolean shaEmpty = sha256 == null || sha256.isEmpty();
            return "decrypt+deserialize ok format="
                    + format
                    + " properties.sha256 empty="
                    + shaEmpty
                    + (shaEmpty ? "" : " sha256=" + sha256)
                    + (name == null || name.isBlank() ? "" : " name=" + name.trim())
                    + " defaultTexture=" + defaultTexture
                    + " textures=[" + textureKeys + "]";
        } finally {
            close.invoke(deserializer);
        }
    }

    private static String readSha256(Object model) throws ReflectiveOperationException {
        Object properties = model.getClass().getField("properties").get(model);
        if (properties == null) return "";
        Object value = properties.getClass().getField("sha256").get(properties);
        return value == null ? "" : value.toString();
    }

    private static int readFormatVersion(Object model) throws ReflectiveOperationException {
        return model.getClass().getField("formatVersion").getInt(model);
    }

    private static String readMetadataName(Object model) throws ReflectiveOperationException {
        Object metadata = model.getClass().getField("metadata").get(model);
        if (metadata == null) return "";
        return (String) metadata.getClass().getField("name").get(metadata);
    }

    private static String readDefaultTexture(Object model) throws ReflectiveOperationException {
        Object properties = model.getClass().getField("properties").get(model);
        if (properties == null) return "";
        Object value = properties.getClass().getField("defaultTexture").get(properties);
        return value == null ? "" : value.toString();
    }

    @SuppressWarnings("unchecked")
    private static String readMainTextureKeys(Object model) throws ReflectiveOperationException {
        Object mainEntity = model.getClass().getField("mainEntity").get(model);
        if (mainEntity == null) return "";
        Object textures = mainEntity.getClass().getField("textures").get(mainEntity);
        if (!(textures instanceof java.util.Map<?, ?> map)) return "";
        return map.keySet().stream().map(Object::toString).sorted().reduce((a, b) -> a + ", " + b).orElse("");
    }

    private static byte[] decryptYsmFile(byte[] raw, ClassLoader ysmLoader) throws ReflectiveOperationException {
        for (String className :
                new String[] {"crypt.YsmCrypt", "util.YsmCrypt", "util.crypto.YsmCrypt", "rip.ysm.security.YsmCrypt"}) {
            try {
                Class<?> crypt = Class.forName(className.contains("rip.") ? className : YSM_PACKAGE + className, false, ysmLoader);
                Method method = crypt.getMethod("decryptYsmFile", byte[].class);
                return (byte[]) method.invoke(null, raw);
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
                // try next layout
            }
        }
        Class<?> crypt = Class.forName("rip.ysm.security.YsmCrypt", false, ysmLoader);
        Method method = crypt.getMethod("decryptYsmFile", byte[].class);
        return (byte[]) method.invoke(null, raw);
    }

    private static ClassLoader ysmClassLoader() {
        return ModList.get()
                .getModContainerById(YsmInstalledYsm.MOD_ID)
                .map(container -> container.getMod().getClass().getClassLoader())
                .orElse(YsmBundledModelParseProbe.class.getClassLoader());
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }
}