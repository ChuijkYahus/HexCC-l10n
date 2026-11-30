package alexyzer.hexcc.mixin.codec;

import alexyzer.hexcc.misc.LuaOps;
import alexyzer.hexcc.mixincompanion.LuaIotaCodecs;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import com.mojang.serialization.*;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.stream.Stream;

@Mixin(targets = "at.petrak.hexcasting.api.casting.iota.EntityIota$1")
public abstract class EntityIotaCodecRedirector {
    @Shadow
    @Mutable
    public static @Final MapCodec<EntityIota> CODEC;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void wrapCodec(CallbackInfo ci) {
        final var ORIGINAL = CODEC;
        CODEC = new MapCodec<>() {
            @Override
            public <T> RecordBuilder<T> encode(EntityIota input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.SIMPLE_ENTITY_IOTA_CODEC : ORIGINAL).encode(input, ops, prefix);
            }

            @Override
            public <T> DataResult<EntityIota> decode(DynamicOps<T> ops, MapLike<T> input) {
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.SIMPLE_ENTITY_IOTA_CODEC : ORIGINAL).decode(ops, input);
            }

            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return (ops == LuaOps.INSTANCE ? LuaIotaCodecs.SIMPLE_ENTITY_IOTA_CODEC : ORIGINAL).keys(ops);
            }
        };
    }
}
