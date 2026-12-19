package com.ldtteam.blockui.binding;

import javax.annotation.Nullable;

/**
 * Runtime values for {@code {name}} placeholders in GUI XML text attributes (after i18n {@code $(key)} resolution).
 */
@FunctionalInterface
public interface BindingContext
{
    /**
     * @param key placeholder name from XML (without braces)
     * @return replacement value, or {@code null} if unset (see {@link BindingTextParser} for missing-key policy)
     */
    @Nullable
    String get(String key);
}