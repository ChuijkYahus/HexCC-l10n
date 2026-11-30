package alexyzer.hexcc.mixin.codec;

import alexyzer.hexcc.util.IotaSerialization;
import alexyzer.hexcc.util.LuaOps;
import alexyzer.hexcc.util.Misc;
import at.petrak.hexcasting.api.casting.iota.*;
import at.petrak.hexcasting.api.utils.TreeList;
import at.petrak.hexcasting.common.lib.hex.HexIotaTypes;
import at.petrak.hexcasting.xplat.IXplatAbstractions;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.*;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.ObjectUtils;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.function.Supplier;

@Mixin(IotaType.class)
public class TypedIotaCodecRedirector {
    @Shadow
    @Mutable
    public static @Final Codec<Iota> TYPED_CODEC;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void wrapCodec(CallbackInfo ci) {
        final var ORIGINAL = TYPED_CODEC;
        TYPED_CODEC = new Codec<>() {
            @Override
            public <T> DataResult<T> encode(Iota input, DynamicOps<T> ops, T prefix) {
                return (ops == LuaOps.INSTANCE ? LUA_IOTA_CODEC : ORIGINAL).encode(input, ops, prefix);
            }

            @Override
            public <T> DataResult<Pair<Iota, T>> decode(DynamicOps<T> ops, T input) {
                return (ops == LuaOps.INSTANCE ? LUA_IOTA_CODEC : ORIGINAL).decode(ops, input);
            }
        };
    }

    @Unique
    private static final Codec<Iota> LUA_IOTA_CODEC = new Codec<>() {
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
                    luaIota.add("type", (T) Misc.writeResLocWithHexDefault(typeResLoc));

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
                        var typeResLoc = Misc.parseWithHexDefault(typeStr);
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
}
