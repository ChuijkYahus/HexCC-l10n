package alexyzer.hexcc.misc;

import com.google.common.collect.ImmutableMap;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.MapLike;
import org.apache.commons.lang3.ObjectUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public class LuaOps implements DynamicOps<Object> {

    public static final LuaOps INSTANCE = new LuaOps();

    @Override
    public Object empty() {
        //Nil is a value in lua, but DataResult can't work with null.
        return ObjectUtils.NULL;
    }

    @Override
    public <U> U convertTo(DynamicOps<U> outOps, Object input) {
        return switch (input) {
            case null -> outOps.empty();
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
    public DataResult<Object> mergeToList(Object input, Object value) {
        var nullableInput = unwrapAsNullable(input);
        var notNullValue = wrapAsNotNullable(value);

        if (nullableInput instanceof Map<?, ?> map) {
            return getList(map).map(forEach -> {
                var merged = Stream.builder();
                forEach.accept(merged);
                merged.accept(notNullValue);
                return createList(merged.build());
            });
        }

        if (nullableInput == null) return DataResult.success(
                notNullValue != empty() ?
                        Map.of(1.0, notNullValue) :
                        Map.of("n", 1.0)
        );

        return DataResult.error(() -> "Not a list: " + input);
    }

    //Needed, otherwise default implementation returns prefix (which is empty()) on empty list
    //Plus a bit more efficient than merging one by one
    @Override
    public DataResult<Object> mergeToList(Object list, List<Object> values) {
        var nullableList = unwrapAsNullable(list);

        if (nullableList instanceof Map<?, ?> map) {
            return getList(map).map(forEachInPrefix -> {
                var merged = Stream.builder();
                forEachInPrefix.accept(merged);
                values.forEach(merged);
                return createList(merged.build());
            });
        }

        if (nullableList == null) return DataResult.success(
                createList(values.stream())
        );

        return DataResult.error(() -> "Not a list: " + list);
    }

    @Override
    public DataResult<Object> mergeToMap(Object input, @NotNull Object key, Object value) {
        var nullableInput = unwrapAsNullable(input);
        if (nullableInput != null && !(nullableInput instanceof Map<?, ?>))
            return DataResult.error(() -> "Not a map: " + input);

        if (unwrapAsNullable(key) == null)
            return DataResult.error(() -> "Key cannot be null");

        var nullableValue = unwrapAsNullable(value);

        if (nullableInput instanceof Map<?, ?> map) {
            if (nullableValue == null) return DataResult.success(input);
            if (!map.isEmpty()) {
                var merged = ImmutableMap.builderWithExpectedSize(map.size() + 1);
                merged.putAll(map);
                merged.put(key, value);
                return DataResult.success(merged.buildKeepingLast());
            } else {
                return DataResult.success(Map.of(key, value));
            }
        } else return DataResult.success(
                nullableValue != null ?
                        Map.of(key, value) :
                        Map.of()
        );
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
                if (unwrapAsNullable(v) != null) {
                    mapBuilder.put(n, v);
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
    @SuppressWarnings("unchecked")
    public DataResult<Stream<Object>> getStream(Object input) {
        if (!(input instanceof Map<?, ?> map))
            return DataResult.error(() -> "Not a list: " + input);

        return DataResult.success(StreamSupport.stream(
                TableSpliterator.create((Map<Object, Object>) map),
                false
        ));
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
    @SuppressWarnings({"unchecked", "StatementWithEmptyBody"})
    public DataResult<Consumer<Consumer<Object>>> getList(Object input) {
        if (!(input instanceof Map<?, ?> map))
            return DataResult.error(() -> "Not a list: " + input);

        return DataResult.success(elementConsumer -> {
            var tableSpliterator = TableSpliterator.create((Map<Object, Object>) map);
            while (tableSpliterator.tryAdvance(elementConsumer)) ;
        });
    }

    @Override
    public DataResult<MapLike<Object>> getMap(Object input) {
        return JavaOps.INSTANCE.getMap(input);
    }

    public static @NotNull Object wrapAsNotNullable(Object o) {
        return o != null ? o : INSTANCE.empty();
    }

    public static @Nullable Object unwrapAsNullable(Object o) {
        return o != INSTANCE.empty() ? o : null;
    }

    public static boolean isValidIntegralDoubleIndex(Object o) {
        return o instanceof Double n &&
               Double.isFinite(n) && n == Math.floor(n) &&
               n >= 1.0 && n <= Integer.MAX_VALUE;
    }

    public static abstract class TableSpliterator implements Spliterator<Object> {

        protected final Map<Object, Object> table;
        protected double i = 1.0;

        protected TableSpliterator(Map<Object, Object> table) {
            this.table = table;
        }

        public static TableSpliterator create(Map<Object, Object> table) {
            var n = table.get("n");
            return isValidIntegralDoubleIndex(n) ?
                    new KnownSize(table, (double) n) :
                    new Sparse(table);
        }

        @Override
        public int characteristics() {
            return ORDERED | SIZED | NONNULL;
        }

        public static class KnownSize extends TableSpliterator {

            private final double size;

            public KnownSize(Map<Object, Object> table, double knownSize) {
                super(table);
                size = knownSize;
            }

            @Override
            public boolean tryAdvance(Consumer<? super Object> action) {
                if (i <= size) {
                    var v = table.get(i++);
                    action.accept(wrapAsNotNullable(v));
                    return true;
                }
                return false;
            }

            @Override
            public Spliterator<Object> trySplit() {
                return null;
            }

            @Override
            public long estimateSize() {
                return (long) (size - i + 1);
            }
        }

        public static class Sparse extends TableSpliterator {

            private final double[] integralKeys;
            private int numKeys = 0;
            private int integralKeyIdx = 0;
            private double integralKey;

            public Sparse(Map<Object, Object> table) {
                super(table);

                //Collect valid keys
                integralKeys = new double[table.size()];
                table.forEach((k, v) -> {
                    if (isValidIntegralDoubleIndex(k)) {
                        integralKeys[numKeys++] = (double) k;
                    }
                });
                Arrays.sort(
                        this.integralKeys,
                        //Tail may not be initialized
                        0, numKeys
                );

                if (numKeys > 0) {
                    integralKey = this.integralKeys[0];
                } else {
                    //Nothing  to iterate
                    integralKey = -1;
                }
            }

            @Override
            public boolean tryAdvance(Consumer<? super Object> action) {
                if (!(integralKey >= 1.0)) return false;

                //Wait for present key
                if (i == integralKey) {
                    action.accept(wrapAsNotNullable(table.get(i)));
                    i++;

                    //Advance to next expected key
                    if (++integralKeyIdx < numKeys) {
                        integralKey = integralKeys[integralKeyIdx];
                    } else {
                        //Finish iteration
                        integralKey = -1;
                    }
                } else {
                    //Pass holes
                    action.accept(INSTANCE.empty());
                    i++;
                }

                return true;
            }

            @Override
            public Spliterator<Object> trySplit() {
                return null;
            }

            @Override
            public long estimateSize() {
                if (integralKey >= 1) {
                    var maxKey = integralKeys[numKeys - 1];
                    return (long) (maxKey - i + 1);
                }
                return 0;
            }
        }
    }
}
