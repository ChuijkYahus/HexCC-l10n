package alexyzer.hexcc.misc;

import com.google.common.collect.ImmutableMap;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.MapLike;
import dan200.computercraft.api.lua.LuaTable;
import org.apache.commons.lang3.ObjectUtils;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class LuaOps implements DynamicOps<Object> {

    public static final LuaOps INSTANCE = new LuaOps();

    /**
     * @return sequence {@code table.size()} or {@code -1} if not sequence.
     **/
    @Deprecated
    public static int getSequence(Map<?, ?> table) {
        if (table instanceof LuaTable<?, ?> luaTable) {
            return luaTable.size() == luaTable.length() ? luaTable.size() : -1;
        } else {
            var sequence = 0;
            while (table.containsKey((double) (sequence + 1))) sequence++;
            return table.size() == sequence ? sequence : -1;
        }
    }

    @Override
    public Object empty() {
        //Nil is a value in lua, but DataResult can't work with null.
        return ObjectUtils.NULL;
    }

    @Override
    public <U> U convertTo(DynamicOps<U> outOps, Object input) {
        return switch (input) {
            case ObjectUtils.Null nil -> outOps.empty();
            case Map<?, ?> map -> convertMap(outOps, input);
            case List<?> list -> convertList(outOps, input);
            case String value -> outOps.createString(value);
            case Boolean value -> outOps.createBoolean(value);
            case Number value -> outOps.createNumeric(value);
            default -> throw new IllegalStateException("Don't know how to convert " + input);
        };
    }

    @Override
    public Object createNumeric(Number num) {
        return JavaOps.INSTANCE.createNumeric(num);
    }

    @Override
    public DataResult<Number> getNumberValue(Object input) {
        return JavaOps.INSTANCE.getNumberValue(input);
    }

    @Override
    public Object createString(String str) {
        return JavaOps.INSTANCE.createString(str);
    }

    @Override
    public DataResult<String> getStringValue(Object input) {
        return JavaOps.INSTANCE.getStringValue(input);
    }

    @Override
    public DataResult<Object> mergeToList(Object input, @NotNull Object value) {
        var nullableValue = value != empty() ? value : null;
        return switch (input) {
            case ObjectUtils.Null nil -> nullableValue != null ?
                    DataResult.success(Map.of(1.0, nullableValue)) :
                    DataResult.success(Map.of("n", 1.0));
            case Map<?, ?> list -> getList(list).map(forEach -> {
                var merged = Stream.builder();
                forEach.accept(merged);
                merged.accept(nullableValue);
                return createList(merged.build());
            });
            default -> DataResult.error(() -> "Not a list: " + input);
        };
    }

    @Override
    public DataResult<Object> mergeToMap(Object input, @NotNull Object key, @NotNull Object value) {
        if (input != empty() && !(input instanceof Map<?, ?>))
            return DataResult.error(() -> "Not a map: " + input);

        if (key == empty()) return DataResult.error(() -> "Key cannot be null");

        if (/*input nil*/!(input instanceof Map<?, ?> map))
            return DataResult.success(value != empty() ? Map.of(key, value) : Map.of());

        if (value == empty()) return DataResult.success(input);
        if (map.isEmpty()) return DataResult.success(Map.of(key, value));

        var merged = ImmutableMap.builderWithExpectedSize(map.size() + 1);
        merged.putAll(map);
        merged.put(key, value);

        return DataResult.success(merged.buildKeepingLast());
    }

    @Override
    public DataResult<Stream<Pair<Object, Object>>> getMapValues(Object input) {
        if (input instanceof Map<?, ?> map) {
            var entries = Stream.<Pair<Object, Object>>builder();
            map.forEach((k, v) ->
                    entries.accept(Pair.of(k, v))
            );
            return DataResult.success(entries.build());
        }
        return DataResult.error(() -> "Not a map: " + input);
    }

    @Override
    public Object createMap(Stream<Pair<Object, Object>> map) {
        return JavaOps.INSTANCE.createMap(map);
    }

    @Override
    public Object createList(Stream<Object> input) {
        var mapBuilder = ImmutableMap.builder();

        var perElement = new Consumer<>() {
            double n = 0.0;
            boolean sparse = false;

            @Override
            public void accept(Object v) {
                n++;
                var nullableV = v != empty() ? v : null;
                if (nullableV != null) {
                    mapBuilder.put(n, nullableV);
                } else {
                    sparse = true;
                }
            }
        };
        input.forEachOrdered(perElement);

        if (perElement.sparse)
            mapBuilder.put("n", perElement.n);

        return mapBuilder.build();
    }

    @Override
    public DataResult<Stream<Object>> getStream(Object input) {
        if (!(input instanceof Map<?, ?>))
            return DataResult.error(() -> "Not a list: " + input);

        var streamBuilder = Stream.builder();
        return getList(input).map(forEach -> {
            forEach.accept(streamBuilder);
            return streamBuilder.build();
        });
    }

    @Override
    public Object remove(Object input, String key) {
        if (input instanceof Map<?, ?> map) {
            var mapBuilder = ImmutableMap.builderWithExpectedSize(map.size());
            map.forEach((k, v) -> {
                if (!k.equals(key)) {
                    mapBuilder.put(k, v);
                }
            });
            return mapBuilder.build();
        }
        return input;
    }

    @Override
    public DataResult<Consumer<Consumer<Object>>> getList(Object input) {
        if (!(input instanceof Map<?, ?> map))
            return DataResult.error(() -> "Not a list: " + input);

        var n = map.get("n");
        //sequence
        if (n == null) {
            return DataResult.success(action -> {
                var i = 0.0;
                Object v;
                while ((v = map.get(++i)) != null) {
                    action.accept(v);
                }
            });
        }
        //sparse
        if (n instanceof Number num) {
            var size = num.doubleValue();
            if (size == (int) size && size >= 1.0) {
                return DataResult.success(action -> {
                    for (var i = 1.0; i <= size; i++) {
                        var v = map.get(i);
                        action.accept(v != null ? v : empty());
                    }
                });
            }
        }
        return DataResult.error(() -> "Expected 'n' to be a positive integer, but got: " + n);
    }

    @Override
    public DataResult<MapLike<Object>> getMap(Object input) {
        return JavaOps.INSTANCE.getMap(input);
    }
}
