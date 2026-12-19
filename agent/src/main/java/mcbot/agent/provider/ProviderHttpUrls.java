package mcbot.agent.provider;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class ProviderHttpUrls {

    private ProviderHttpUrls() {}

    static String openAiChatCompletionsUrl(String baseUrl) {
        String trimmed = baseUrl.replaceAll("/+$", "");
        if (trimmed.endsWith("/v1")) {
            return trimmed + "/chat/completions";
        }
        return trimmed + "/v1/chat/completions";
    }

    static String claudeMessagesUrl(String baseUrl) {
        String base = baseUrl.replaceAll("/+$", "");
        if (base.endsWith("/messages")) {
            return base;
        }
        if (base.endsWith("/v1")) {
            return base + "/messages";
        }
        return base + "/v1/messages";
    }

    static String googleGenerateContentUrl(String baseUrl, String model) {
        String base = baseUrl.replaceAll("/+$", "");
        if (base.contains(":generateContent")) {
            return base;
        }
        if (base.matches(".*/models/[^/]+$")) {
            return base + ":generateContent";
        }
        return base + "/models/" + encodePathSegment(model) + ":generateContent";
    }

    private static String encodePathSegment(String model) {
        return URLEncoder.encode(model, StandardCharsets.UTF_8).replace("+", "%20");
    }
}