package mcbot.plugin.ysm.forge.dev;

import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.resource.YSMBinarySerializer;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import rip.ysm.security.YSMByteBuf;
import rip.ysm.security.YsmCrypt;

/**
 * Re-exports legacy format-1 {@code furina_v2.6.ysm} to OpenYSM format 32 for server cache + on-disk custom model.
 * Run via {@code ./gradlew -p mod :plugin:ysm:forge:reexportFurina} (JDK 17).
 */
public final class FurinaYsmReexport {
    private static final int EXPORT_FORMAT = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Companion default skin when metadata omits {@code default_texture} (legacy format-1). */
    public static final String FURINA_DEFAULT_TEXTURE = "texture.png";

    private FurinaYsmReexport() {}

    public static void main(String[] args) throws Exception {
        Path repoRoot = Path.of(".").toAbsolutePath().normalize();
        if (repoRoot.getFileName().toString().equals("forge")) {
            repoRoot = repoRoot.getParent().getParent().getParent().getParent();
        } else if (repoRoot.endsWith("mod")) {
            repoRoot = repoRoot.getParent();
        }
        Path moduleRoot = repoRoot.resolve("mod/plugin/ysm/forge");
        Path source = sourceBytes(args, moduleRoot);
        Path outDev = moduleRoot.resolve("dev/furina_v2.6.ysm");

        byte[] encrypted = reexport(source);
        Files.createDirectories(outDev.getParent());
        Files.write(outDev, encrypted);

        validate(encrypted);
        System.out.println("Wrote " + outDev + " (" + encrypted.length + " bytes)");
        System.out.println("Gradle processResources copies dev/ into META-INF/mcbot/bundled on build.");
    }

    private static Path sourceBytes(String[] args, Path moduleRoot) throws Exception {
        if (args.length > 0) {
            return Path.of(args[0]);
        }
        Path downloads = Path.of(System.getProperty("user.home")).resolve("Downloads/furina_v2.6.ysm");
        if (Files.isRegularFile(downloads)) {
            return downloads;
        }
        Path gitLegacy = moduleRoot.resolve("build/tmp/furina_legacy_format1.ysm");
        if (!Files.isRegularFile(gitLegacy)) {
            throw new IllegalStateException(
                    "No input .ysm; pass path argument or place legacy file in Downloads/");
        }
        return gitLegacy;
    }

    static byte[] reexport(Path encryptedSource) throws Exception {
        byte[] raw = Files.readAllBytes(encryptedSource);
        byte[] decrypted = YsmCrypt.decryptYsmFile(raw);
        RawYsmModel model;
        try (YSMBinaryDeserializer deserializer = new YSMBinaryDeserializer(decrypted)) {
            model = deserializer.deserializeKeepOpen();
            if (model.formatVersion >= 9) {
                deserializer.parseYSMFooter(model);
            }
        }
        normalizeLegacyModel(model);
        byte[] clearCore = finalizeCoreBytes(model);

        RawYsmModel roundTrip;
        try (YSMBinaryDeserializer check = new YSMBinaryDeserializer(clearCore, EXPORT_FORMAT)) {
            roundTrip = check.deserializeKeepOpen();
        }
        if (roundTrip.properties.sha256 == null || roundTrip.properties.sha256.isEmpty()) {
            throw new IllegalStateException("round-trip core missing properties.sha256");
        }

        return encryptYsmExport(clearCore, model);
    }

    private static void normalizeLegacyModel(RawYsmModel model) throws Exception {
        if (model.metadata.name == null || model.metadata.name.isBlank()) {
            model.metadata.name = "furina_v2.6";
        }
        ensureProjectileTextures(model);
        String defaultTexture = model.properties.defaultTexture;
        if (defaultTexture == null || defaultTexture.isBlank() || "default".equals(defaultTexture)) {
            Set<String> keys = model.mainEntity.textures.keySet();
            if (keys.contains(FURINA_DEFAULT_TEXTURE)) {
                model.properties.defaultTexture = FURINA_DEFAULT_TEXTURE;
            } else if (!keys.isEmpty()) {
                String picked = keys.stream()
                        .filter(k -> !k.toLowerCase(Locale.ROOT).contains("arrow"))
                        .findFirst()
                        .orElse(keys.iterator().next());
                model.properties.defaultTexture = picked;
            } else {
                model.properties.defaultTexture = FURINA_DEFAULT_TEXTURE;
            }
        }
        if (model.footer == null) {
            model.footer = new RawYsmModel.RawFooter();
        }
        model.footer.version = EXPORT_FORMAT;
        model.footer.unkInt1 = 1;
        byte[] randBytes = new byte[8];
        RANDOM.nextBytes(randBytes);
        model.footer.rand = HexFormat.of().formatHex(randBytes);
        model.footer.time = System.currentTimeMillis() / 1000L;
        model.footer.extra = "mcbot re-export";
        model.footer.unkInt2 = 0;
        model.formatVersion = EXPORT_FORMAT;
    }

    /** OpenYSM serializer expects each projectile sub-entity to carry a base texture entry. */
    private static void ensureProjectileTextures(RawYsmModel model) throws Exception {
        for (RawYsmModel.RawSubEntity projectile : model.projectiles.values()) {
            if (projectile.textures != null && !projectile.textures.isEmpty()) {
                continue;
            }
            if (projectile.textures == null) {
                projectile.textures = new LinkedHashMap<>();
            }
            RawYsmModel.RawTexture placeholder = new RawYsmModel.RawTexture();
            placeholder.name = "arrow.png";
            placeholder.width = 1;
            placeholder.height = 1;
            placeholder.imageFormat = 2;
            placeholder.data = minimalPng();
            placeholder.hash = sha256Hex(placeholder.data);
            projectile.textures.put(placeholder.name, placeholder);
        }
    }

    private static byte[] minimalPng() {
        return HexFormat.of()
                .parseHex(
                        "89504e470d0a1a0a0000000d494844520001000001000108060000001f15c4890000000a49444154789c63000100000500010d0a2db40000000049454e44ae426082");
    }

    private static byte[] finalizeCoreBytes(RawYsmModel model) throws Exception {
        model.properties.sha256 = "";
        byte[] draft = serializeCore(model);
        model.properties.sha256 = sha256Hex(draft);
        return serializeCore(model);
    }

    private static byte[] serializeCore(RawYsmModel model) throws Exception {
        try (YSMByteBuf buf = YSMBinarySerializer.serialize(model, EXPORT_FORMAT, true)) {
            byte[] bytes = new byte[buf.getRawBuf().readableBytes()];
            buf.getRawBuf().readBytes(bytes);
            return bytes;
        }
    }

    private static byte[] encryptYsmExport(byte[] clearCore, RawYsmModel model) throws Exception {
        try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer(64 + clearCore.length))) {
            outBuf.writeDword(EXPORT_FORMAT);
            outBuf.getRawBuf().writeBytes(clearCore);
            outBuf.writeVarInt(EXPORT_FORMAT);
            outBuf.writeVarInt(1);
            outBuf.writeString(model.footer.rand != null ? model.footer.rand : "");
            outBuf.writeVarLong(model.footer.time);
            outBuf.writeString(model.footer.extra != null ? model.footer.extra : "");
            outBuf.writeVarInt(0);
            byte[] rawBytes = new byte[outBuf.getRawBuf().readableBytes()];
            outBuf.getRawBuf().readBytes(rawBytes);
            return YsmCrypt.encryptYsmFile(rawBytes);
        }
    }

    static void validate(byte[] encrypted) throws Exception {
        byte[] decrypted = YsmCrypt.decryptYsmFile(encrypted);
        RawYsmModel model;
        try (YSMBinaryDeserializer deserializer = new YSMBinaryDeserializer(decrypted)) {
            model = deserializer.deserializeKeepOpen();
            deserializer.parseYSMFooter(model);
        }
        String sha = model.properties.sha256;
        if (sha == null || sha.isEmpty()) {
            throw new IllegalStateException("exported model has empty properties.sha256");
        }
        Set<String> textures = model.mainEntity.textures.keySet();
        String summary = textures.stream().sorted().collect(Collectors.joining(", "));
        System.out.println("validate: format=" + model.formatVersion + " sha256=" + sha);
        System.out.println("validate: defaultTexture=" + model.properties.defaultTexture);
        System.out.println("validate: mainEntity.textures=[" + summary + "]");
        if (textures.stream().anyMatch(t -> t.equals("arrow.png")) && textures.size() == 1) {
            throw new IllegalStateException("only arrow.png in main textures — likely corrupt export");
        }
        String def = model.properties.defaultTexture;
        if (def != null && def.toLowerCase(Locale.ROOT).contains("arrow")) {
            throw new IllegalStateException("default texture must not be projectile: " + def);
        }
    }

    private static String sha256Hex(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(data));
    }
}