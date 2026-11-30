package alexyzer.hexcc.mixin.codec;

import alexyzer.hexcc.misc.LuaOps;
import alexyzer.hexcc.mixincompanion.LuaIotaCodecs;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.IotaType;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.LUA_TYPED_IOTA_CODEC : ORIGINAL).encode(input, ops, prefix);
            }

            @Override
            public <T> DataResult<Pair<Iota, T>> decode(DynamicOps<T> ops, T input) {
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.LUA_TYPED_IOTA_CODEC : ORIGINAL).decode(ops, input);
            }
        };
    }
}
