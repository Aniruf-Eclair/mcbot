package mcbot.agent.provider;

import java.nio.ByteBuffer;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.provider.domain.ModelImage;

/** Admission estimate for trusted, locally encoded PNGs. No image decompression on the query thread. */
public final class ModelImages {
    private static final int MAX_PNG_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CAPTION_CHARS = 8192;
    private static final int BASE_TOKENS = 128;
    private static final int TILE_SIZE = 512;
    private static final int TILE_TOKENS = 384;

    private ModelImages() {}

    public static int minimumTokens() {
        return BASE_TOKENS + TILE_TOKENS;
    }

    /** Conservative local reserve, not provider billing. Invalid or over-limit inputs cannot fit. */
    public static int estimateTokens(ModelImage image) {
        if (image == null) return 0;
        byte[] bytes = image.getPng();
        String caption = image.getCaption();
        if (bytes == null || bytes.length < 57 || bytes.length > MAX_PNG_BYTES
                || caption == null || caption.isBlank() || caption.length() > MAX_CAPTION_CHARS) {
            return Integer.MAX_VALUE;
        }
        var png = ByteBuffer.wrap(bytes);
        if (png.getLong() != 0x89504e470d0a1a0aL || png.getLong() != 0x0000000d49484452L
                || png.getLong(bytes.length - 8) != 0x49454e44ae426082L) return Integer.MAX_VALUE;
        int width = png.getInt();
        int height = png.getInt();
        if (width <= 0 || height <= 0 || width > 8192 || height > 8192) return Integer.MAX_VALUE;
        int tiles = ((width + TILE_SIZE - 1) / TILE_SIZE) * ((height + TILE_SIZE - 1) / TILE_SIZE);
        return BASE_TOKENS + TILE_TOKENS * tiles + ConversationWindow.estimateTokens(caption);
    }
}
