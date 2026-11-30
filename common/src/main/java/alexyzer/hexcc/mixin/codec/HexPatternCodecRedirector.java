package alexyzer.hexcc.mixin.codec;

import alexyzer.hexcc.misc.LuaOps;
import alexyzer.hexcc.mixincompanion.LuaIotaCodecs;
import at.petrak.hexcasting.api.casting.math.HexPattern;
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

@Mixin(HexPattern.class)
public abstract class HexPatternCodecRedirector {
    @Shadow
    @Mutable
    public static @Final Codec<HexPattern> CODEC;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void wrapCodec(CallbackInfo ci) {
        final var ORIGINAL = CODEC;
        CODEC = new Codec<>() {
            @Override
            public <T> DataResult<T> encode(HexPattern input, DynamicOps<T> ops, T prefix) {
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.OLD_PATTERN_CODEC : ORIGINAL).encode(input, ops, prefix);
            }

            @Override
            public <T> DataResult<Pair<HexPattern, T>> decode(DynamicOps<T> ops, T input) {
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.OLD_PATTERN_CODEC : ORIGINAL).decode(ops, input);
            }
        };
    }
}
