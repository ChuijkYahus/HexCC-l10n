package alexyzer.hexcc.mixin.codec;

import alexyzer.hexcc.HexCCConfig;
import alexyzer.hexcc.util.LuaOps;
import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import at.petrak.hexcasting.api.casting.math.HexSignature;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Locale;
import java.util.stream.Stream;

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
                return (ops == LuaOps.INSTANCE ? OLD_PATTERN_CODEC : ORIGINAL).encode(input, ops, prefix);
            }

            @Override
            public <T> DataResult<Pair<HexPattern, T>> decode(DynamicOps<T> ops, T input) {
                return (ops == LuaOps.INSTANCE ? OLD_PATTERN_CODEC : ORIGINAL).decode(ops, input);
            }
        };
    }

    @Unique
    private static final Codec<HexPattern> OLD_PATTERN_CODEC = new MapCodec<HexPattern>() {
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
}
