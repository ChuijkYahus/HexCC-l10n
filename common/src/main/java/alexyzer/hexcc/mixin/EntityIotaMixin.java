package alexyzer.hexcc.mixin;

import alexyzer.hexcc.mixincompanion.EntityIotaHexCCAccess;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityIota.class)
public class EntityIotaMixin implements EntityIotaHexCCAccess {
    @Unique
    private boolean hexcc$artificial = false;

    @Override
    public boolean hexcc$isArtificial() {
        return hexcc$artificial;
    }

    @Override
    public void hexcc$setArtificial(boolean value) {
        hexcc$artificial = value;
    }
}
