package com.ldtteam.blockui.binding;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class BindingContexts
{
  private static final BindingContext EMPTY = key -> null;

  private BindingContexts() {}

  public static BindingContext empty()
  {
    return EMPTY;
  }

  public static BindingContext of(Map<String, String> values)
  {
    Objects.requireNonNull(values, "values");
    if (values.isEmpty())
    {
      return EMPTY;
    }
    final Map<String, String> copy = new HashMap<>(values);
    return key -> copy.get(key);
  }

  public static MapBindingContext builder()
  {
    return new MapBindingContext();
  }

  public static final class MapBindingContext implements BindingContext
  {
    private final Map<String, String> values = new HashMap<>();

    public MapBindingContext put(String key, String value)
    {
      values.put(key, value);
      return this;
    }

    public BindingContext build()
    {
      return values.isEmpty() ? EMPTY : of(Collections.unmodifiableMap(values));
    }

    @Override
    public String get(String key)
    {
      return values.get(key);
    }
  }
}