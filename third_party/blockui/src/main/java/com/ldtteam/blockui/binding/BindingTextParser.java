package com.ldtteam.blockui.binding;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves GUI text: i18n {@code $(key)} / {@code ${key}} first, then context {@code {var}} placeholders.
 *
 * <p>Missing binding keys are replaced with the empty string (see third_party README).
 */
public final class BindingTextParser
{
  private static final Pattern I18N_PATTERN = Pattern.compile("\\$[({](\\S+)[})]");
  private static final Pattern BINDING_PATTERN = Pattern.compile("\\{([\\w.-]+)\\}");

  private BindingTextParser() {}

  /**
   * @param raw     attribute value from XML
   * @param context runtime bindings (may be {@code null} → treated as empty)
   */
  public static String parseRawText(@Nullable String raw, @Nullable BindingContext context)
  {
    String result = raw == null ? "" : raw;
    final Matcher i18n = I18N_PATTERN.matcher(result);
    while (i18n.find())
    {
      String translated = I18n.get(i18n.group(1));
      if (translated.equals(i18n.group(1)))
      {
        translated = "MISSING: " + i18n.group(1);
      }
      result = result.replace(i18n.group(0), translated);
    }

    final BindingContext ctx = context != null ? context : BindingContexts.empty();
    final Matcher binding = BINDING_PATTERN.matcher(result);
    final StringBuffer out = new StringBuffer();
    while (binding.find())
    {
      final String key = binding.group(1);
      final String value = ctx.get(key);
      binding.appendReplacement(out, Matcher.quoteReplacement(value != null ? value : ""));
    }
    binding.appendTail(out);
    return out.toString();
  }

  public static MutableComponent toComponent(@Nullable String raw, @Nullable BindingContext context)
  {
    final String result = parseRawText(raw, context);
    return result.isEmpty() ? Component.empty() : Component.literal(result);
  }

  public static List<MutableComponent> toMultiline(@Nullable String raw, @Nullable BindingContext context)
  {
    return Arrays.stream(parseRawText(raw, context).split("(\\\\n|\\n)")).map(Component::literal).toList();
  }
}