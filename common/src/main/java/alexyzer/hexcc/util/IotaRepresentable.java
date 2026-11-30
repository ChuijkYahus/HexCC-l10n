package alexyzer.hexcc.util;

import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.IotaType;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.common.lib.hex.HexIotaTypes;
import at.petrak.hexcasting.xplat.IXplatAbstractions;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class IotaRepresentable {
    public static @Nullable IotaType<?> getIotaType(Object iotaRepresentable) {
        try {
            return switch (iotaRepresentable) {
                case Iota iota -> iota.getType();
                case Map<?, ?> table -> {
                    //LuaIota
                    var typeField = table.get("type");
                    if (typeField instanceof String typeStr) {
                        var typeResLoc = Misc.parseWithHexDefault(typeStr);
                        yield IXplatAbstractions.INSTANCE.getIotaTypeRegistry().get(typeResLoc);
                    }

                    //List
                    var seq = LuaOps.getSequence(table);
                    if (seq >= 0) yield HexIotaTypes.LIST.get();

                    //Vector
                    if (table.size() == 3)
                        if (table.get("x") instanceof Number)
                            if (table.get("y") instanceof Number)
                                if (table.get("z") instanceof Number)
                                    yield HexIotaTypes.VEC3.get();

                    yield null;
                }
                case Number ignored -> HexIotaTypes.DOUBLE.get();
                case Boolean ignored -> HexIotaTypes.BOOLEAN.get();
                case null -> NullIota.TYPE;
                default -> null;
            };
        } catch (Exception ignored) {
            return null;
        }
    }

    public static Iota getIotaRepresentation(Object iotaRepresentable, boolean moderate) {
        var decodeResult = IotaType.TYPED_CODEC.decode(LuaOps.INSTANCE, iotaRepresentable);
        return decodeResult.getPartialOrThrow().getFirst();
    }

    public static Object getLuaRepresentation(Object iotaRepresentable) {
        return IotaType.TYPED_CODEC.encode((Iota) iotaRepresentable, LuaOps.INSTANCE, null).getPartialOrThrow();
    }
}
