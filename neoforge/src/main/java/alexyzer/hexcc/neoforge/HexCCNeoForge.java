package alexyzer.hexcc.neoforge;

import alexyzer.hexcc.HexCC;
import alexyzer.hexcc.computer.StaffPocketUpgrade;
import alexyzer.hexcc.computer.StaffTurtleUpgrade;
import alexyzer.hexcc.computer.StaffUpgrade;
import alexyzer.hexcc.misc.StaffSaveComponent;
import dan200.computercraft.api.client.turtle.RegisterTurtleModellersEvent;
import dan200.computercraft.api.client.turtle.TurtleUpgradeModeller;
import dan200.computercraft.api.pocket.IPocketUpgrade;
import dan200.computercraft.api.turtle.ITurtleUpgrade;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.concurrent.CompletableFuture;

@Mod(HexCC.MOD_ID)
@EventBusSubscriber(modid = HexCC.MOD_ID)
public final class HexCCNeoForge {

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        HexCC.onCommonSetup();
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(
                Registries.DATA_COMPONENT_TYPE,
                StaffSaveComponent.RESOURCE_LOCATION,
                () -> StaffSaveComponent.INSTANCE
        );

        event.register(
                ITurtleUpgrade.typeRegistry(),
                StaffUpgrade.RESOURCE_LOCATION,
                () -> StaffTurtleUpgrade.TYPE
        );
        event.register(
                IPocketUpgrade.typeRegistry(),
                StaffUpgrade.RESOURCE_LOCATION,
                () -> StaffPocketUpgrade.TYPE
        );
    }

    @SubscribeEvent
    public static void registerTurtleModellers(RegisterTurtleModellersEvent event) {
        event.register(StaffTurtleUpgrade.TYPE, TurtleUpgradeModeller.flatItem());
    }

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent event) {
        event.addListener(
                (barrier, resourceManager, _3, _4, backgroundExecutor, _6) ->
                        CompletableFuture.runAsync(() ->
                                HexCC.onReloadAsync(resourceManager), backgroundExecutor).thenCompose(barrier::wait)
        );
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        HexCC.onServerStopping(event.getServer());
    }
}
