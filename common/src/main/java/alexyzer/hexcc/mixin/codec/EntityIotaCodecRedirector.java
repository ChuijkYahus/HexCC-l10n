package alexyzer.hexcc.mixin.codec;

import alexyzer.hexcc.misc.LuaOps;
import alexyzer.hexcc.mixincompanion.EntityIotaHexCCAccess;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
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
                return (ops == LuaOps.INSTANCE ? SIMPLE_ENTITY_IOTA_CODEC : ORIGINAL).encode(input, ops, prefix);
            }

            @Override
            public <T> DataResult<EntityIota> decode(DynamicOps<T> ops, MapLike<T> input) {
                return (ops == LuaOps.INSTANCE ? SIMPLE_ENTITY_IOTA_CODEC : ORIGINAL).decode(ops, input);
            }

            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return (ops == LuaOps.INSTANCE ? SIMPLE_ENTITY_IOTA_CODEC : ORIGINAL).keys(ops);
            }
        };
    }

    @Unique
    private static final MapCodec<EntityIota> SIMPLE_ENTITY_IOTA_CODEC = RecordCodecBuilder.mapCodec(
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
