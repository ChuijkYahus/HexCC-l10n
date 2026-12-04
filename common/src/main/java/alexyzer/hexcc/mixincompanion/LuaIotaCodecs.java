package alexyzer.hexcc.mixincompanion;

import alexyzer.hexcc.HexCCConfig;
import alexyzer.hexcc.misc.IotaPermit;
import alexyzer.hexcc.misc.IotaSerialization;
import alexyzer.hexcc.misc.LuaOps;
import alexyzer.hexcc.misc.Util;
import at.petrak.hexcasting.api.casting.iota.*;
import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import at.petrak.hexcasting.api.casting.math.HexSignature;
import at.petrak.hexcasting.api.utils.TreeList;
import at.petrak.hexcasting.common.lib.hex.HexIotaTypes;
import at.petrak.hexcasting.xplat.IXplatAbstractions;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.ObjectUtils;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class LuaIotaCodecs {
    public static final Codec<Iota> LUA_TYPED_IOTA_CODEC = new Codec<>() {
        @Override
        @SuppressWarnings("unchecked")
        public <T> DataResult<T> encode(Iota input, DynamicOps<T> luaOps, T ignoredPrefix) {
            Object luaValue;
            switch (input) {
                case NullIota nullIota -> luaValue = LuaOps.INSTANCE.empty();
                case DoubleIota doubleIota -> luaValue = doubleIota.getDouble();
                case BooleanIota booleanIota -> luaValue = booleanIota.getBool();
                case ListIota listIota -> {
                    var iotaList = listIota.getList();
                    var luaList = luaOps.listBuilder();

                    iotaList.foreach(iota -> {
                        luaList.add(iota, this::encode);
                    });

                    luaValue = luaList.build(luaOps.empty()).resultOrPartial().get();
                }
                case Vec3Iota vecIota -> {
                    var vec = vecIota.getVec3();
                    luaValue = Map.of("x", vec.x, "y", vec.y, "z", vec.z);
                }
                case Iota otherIota -> {
                    var iotaType = otherIota.getType();
                    var luaIota = ((MapCodec<Iota>) iotaType.codec()).encode(otherIota, luaOps, luaOps.mapBuilder());

                    var typeResLoc = IXplatAbstractions.INSTANCE.getIotaTypeRegistry().getKey(iotaType);
                    assert typeResLoc != null;
                    luaIota.add("type", (T) Util.writeResLocWithHexDefault(typeResLoc));

                    return luaIota.build(luaOps.emptyMap());
                }
            }
            return new DataResult.Success<>((T) luaValue, Lifecycle.experimental());
        }

        @Override
        public <T> DataResult<Pair<Iota, T>> decode(DynamicOps<T> luaOps, T input) {
            var context = IotaSerialization.getCurrentContext();
            assert context != null;

            if (context.totalSize >= HexIotaTypes.MAX_SERIALIZATION_TOTAL)
                throw new IotaSerialization.DeserializationLimitException();

            context.totalSize++;

            Iota iota;
            Supplier<String> errorMessageSupplier = null;
            switch (input) {
                case Map<?, ?> table -> {
                    //Iota
                    if (table.get("type") instanceof String typeStr) {
                        var typeResLoc = Util.parseWithHexDefault(typeStr);
                        if (context.moderate) {
                            var allowed = IotaPermit.typePermits.getOrDefault(typeResLoc, HexCCConfig.ALLOW_UNKNOWN_IOTAS);
                            if (!allowed) {
                                iota = new GarbageIota();
                                break;
                            }
                        }
                        var iotaType = IXplatAbstractions.INSTANCE.getIotaTypeRegistry().get(typeResLoc);

                        var countBefore = context.totalSize;

                        var iotaResult = iotaType.codec().<T>decode(luaOps, MapLike.forMap((Map<T, T>) table, luaOps));
                        if (iotaResult.isError()) errorMessageSupplier =
                                ((DataResult.Error<? extends Iota>) iotaResult).messageSupplier();

                        var deserializedCount = context.totalSize - countBefore;

                        iota = iotaResult.hasResultOrPartial() ?
                                iotaResult.getPartialOrThrow() :
                                new GarbageIota();

                        var unaccounted = Math.max(deserializedCount, iota.size()) - deserializedCount;
                        context.totalSize += unaccounted;

                        if (context.totalSize > HexIotaTypes.MAX_SERIALIZATION_TOTAL)
                            throw new IotaSerialization.DeserializationLimitException();
                    }
                    //Vector
                    else if (
                            table.size() == 3 &&
                            table.get("x") instanceof Number x &&
                            table.get("y") instanceof Number y &&
                            table.get("z") instanceof Number z
                    ) {
                        iota = new Vec3Iota(new Vec3(x.doubleValue(), y.doubleValue(), z.doubleValue()));
                    }
                    //List
                    else {
                        if (context.depth >= HexIotaTypes.MAX_SERIALIZATION_DEPTH)
                            //TODO maybe other exception
                            throw new IotaSerialization.DeserializationLimitException();

                        context.depth++;

                        var iotaList = new TreeList.TreeListBuilder<Iota>();
                        var result = luaOps.getList(input).<Pair<Iota, T>>map(forEach -> {
                            forEach.accept(elem -> {
                                iotaList.addOne(decode(luaOps, elem).resultOrPartial().map(Pair::getFirst).orElseGet(GarbageIota::new));
                            });
                            return Pair.of(new ListIota(iotaList.result()), null);
                        });

                        context.depth--;
                        return result;
                    }
                }
                case null -> iota = new NullIota();
                case ObjectUtils.Null nil -> iota = new NullIota();
                case Number num -> iota = new DoubleIota(num.doubleValue());
                case Boolean bool -> iota = new BooleanIota(bool);
                default -> {
                    return DataResult.error(() -> "Unexpected value: " + input);
                }
            }
            return errorMessageSupplier == null ?
                    DataResult.success(Pair.of(iota, null)) :
                    DataResult.error(errorMessageSupplier, Pair.of(iota, null));
        }
    };

    public static final Codec<HexPattern> OLD_PATTERN_CODEC = new MapCodec<HexPattern>() {
        @Override
        public <T> RecordBuilder<T> encode(HexPattern input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
            return prefix
                    .add("start_dir", ops.createString(input.getOrientation().name()))
                    .add("angles", ops.createString(input.getSignature().toAnglesString()));
        }

        @Override
        public <T> DataResult<HexPattern> decode(DynamicOps<T> ops, MapLike<T> input) {
            return ops.getStringValue(input.get("angles")).flatMap(angles ->
                    (switch (input.get("start_dir")) {
                        case T present -> ops.getStringValue(present).flatMap(start_dir -> {
                            var simplified = start_dir.toLowerCase(Locale.ROOT).strip().replace("_", "");
                            var dir = switch (simplified) {
                                case "northwest", "nw" -> HexDir.NORTH_WEST;
                                case "west", "w" -> HexDir.WEST;
                                case "southwest", "sw" -> HexDir.SOUTH_WEST;
                                case "southeast", "se" -> HexDir.SOUTH_EAST;
                                case "east", "e" -> HexDir.EAST;
                                case "northeast", "ne" -> HexDir.NORTH_EAST;
                                default -> null;
                            };
                            if (dir != null) return DataResult.success(dir);
                            return DataResult.error(() -> "Unknown orientation: " + start_dir);
                        });
                        case /*absent*/ null -> DataResult.success(HexDir.EAST);
                    }).flatMap(start_dir -> {
                        if (HexCCConfig.ALLOW_INVALID_PATTERNS)
                            return DataResult.success(new HexPattern(start_dir, HexSignature.fromAnglesStringUnchecked(angles)));

                        try {
                            return DataResult.success(HexPattern.fromAngleString(angles, start_dir, true));
                        } catch (Exception e) {
                            return DataResult.error(e::getMessage);
                        }
                    })
            );
        }

        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.of(
                    ops.createString("start_dir"),
                    ops.createString("angles")
            );
        }
    }.codec();

    public static final MapCodec<EntityIota> SIMPLE_ENTITY_IOTA_CODEC = RecordCodecBuilder.mapCodec(
            inst -> inst.group(
                    UUIDUtil.STRING_CODEC.fieldOf("entityId").forGetter(EntityIota::getEntityId),
                    Codec.STRING.optionalFieldOf("entityName").forGetter(iota -> Optional.ofNullable(iota.getRawName()))
            ).apply(inst, (entityId, entityName) -> {
                var entityIota = new EntityIota(entityId, null);
                ((EntityIotaHexCCAccess) entityIota).hexcc$setArtificial(true);
                return entityIota;
            })
    );
}
