package alexyzer.hexcc.computer;

import alexyzer.hexcc.HexCC;
import alexyzer.hexcc.HexCCConfig;
import alexyzer.hexcc.casting.IComputerBasedCastEnv;
import alexyzer.hexcc.casting.LivingPocketCastEnv;
import alexyzer.hexcc.casting.PlayerPocketCastEnv;
import alexyzer.hexcc.casting.TurtleCastEnv;
import alexyzer.hexcc.util.IotaPermit;
import alexyzer.hexcc.util.IotaRepresentable;
import alexyzer.hexcc.util.LanguageWorkaround;
import alexyzer.hexcc.util.StaffSaveComponent;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.sideeffects.OperatorSideEffect;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM;
import at.petrak.hexcasting.api.casting.iota.*;
import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import at.petrak.hexcasting.api.casting.mishaps.Mishap;
import at.petrak.hexcasting.api.casting.mishaps.MishapStackSize;
import at.petrak.hexcasting.api.mod.HexConfig;
import at.petrak.hexcasting.api.utils.TreeList;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import at.petrak.hexcasting.common.lib.hex.HexImageComponents;
import at.petrak.hexcasting.common.lib.hex.HexIotaTypes;
import dan200.computercraft.api.lua.*;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.pocket.IPocketAccess;
import dan200.computercraft.api.turtle.ITurtleAccess;
import dan200.computercraft.api.turtle.TurtleSide;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static alexyzer.hexcc.HexCCConfig.PERSIST_STATE;
import static alexyzer.hexcc.HexCCConfig.REPLENISH_TICKS;
import static alexyzer.hexcc.computer.StaffUpgrade.TYPE_STR;

public class StaffPeripheral implements IPeripheral {

    public CastingEnvironment env;
    public CastingVM vm;
    public IComputerAccess computer;
    public int totalStackSize = 0;

    protected final Supplier<CastingEnvironment> envInitializer;
    public final Supplier<DataComponentPatch> dataGetter;
    public final Consumer<DataComponentPatch> dataSetter;

    public StaffPeripheral(ITurtleAccess turtle, TurtleSide side) {
        dataGetter = () -> turtle.getUpgradeData(side);
        dataSetter = data -> turtle.setUpgradeData(side, data);
        envInitializer = () -> new TurtleCastEnv(turtle);
    }

    public StaffPeripheral(IPocketAccess access) {
        dataGetter = access::getUpgradeData;
        dataSetter = access::setUpgradeData;
        envInitializer = () -> {
            var entity = access.getEntity();
            if (entity instanceof ServerPlayer) return new PlayerPocketCastEnv(access);
            if (entity instanceof LivingEntity) return new LivingPocketCastEnv(access);
            throw new IllegalStateException("Expected to be initialized held by a LivingEntity.");
        };
    }

    @Override
    public @NotNull String getType() {
        return TYPE_STR;
    }

    @Override
    @SuppressWarnings("OptionalAssignedToNull")
    public void attach(@NotNull IComputerAccess computer) {
        //Init here
        this.computer = computer;

        env = envInitializer.get();
        if (PERSIST_STATE) {
            var image = dataGetter.get().get(StaffSaveComponent.INSTANCE);
            var nullableOptionalImage = dataGetter.get().get(StaffSaveComponent.INSTANCE);
            var nullableImage = nullableOptionalImage != null ? nullableOptionalImage.orElse(null) : null;
            vm = new CastingVM(
                    nullableImage != null ? nullableImage : new CastingImage(),
                    env
            );
            recalculateStackSize();
        } else {
            vm = CastingVM.empty(env);
        }

        //In case it got stuck after sudden unload
        needsUpdate = true;
    }

    @Override
    public void detach(@NotNull IComputerAccess computer) {
        //Unload here

        if (HexCCConfig.PERSIST_STATE)
            dataSetter.accept(
                DataComponentPatch
                    .builder()
                    .set(StaffSaveComponent.INSTANCE, vm.getImage())
                    .build()
            );

        env = null;
        vm = null;
        computer = null;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return this == other;
    }

    //This only ever lives on main thread
    public boolean needsUpdate = false;

    public void update() {
        if (vm != null && needsUpdate) {
            needsUpdate = false;
            var image = vm.getImage();

            var replenish_rate = HexConfig.ServerConfigAccess.DEFAULT_MAX_OP_COUNT / REPLENISH_TICKS;
            var ops_consumed = Math.max(image.getOpsConsumed() - replenish_rate, 0);
            if (ops_consumed > 0) needsUpdate = true; //Update until 0

            //Reset cast() call limit
            cast$remaining.set(HexCCConfig.MAX_CASTS_PER_TICK);

            image = image.copy(image.getStack(), image.getParenCount(), image.getParenthesized(), image.getEscapeNext(), image.getSimulateNext(), ops_consumed, image.getComponents());
            vm.setImage(image);
        }
    }


    //Lua

    @LuaFunction(value = "cast", mainThread = true)
    public final MethodResult lua$cast(IArguments args) throws LuaException {
        //This doesn't need additional blocking
        return cast(switch (args.count()) {
            case 0 -> new PatternIota(HexActions.EVAL.value().prototype());
            case 1 -> {
                if (args.getType(0).equals("string"))
                    yield new PatternIota(HexPattern.fromAngleString(args.getString(0), HexDir.NORTH_EAST));
                else
                    yield deserializeIota(args.get(0));
            }
            case 2 -> new PatternIota(HexPattern.fromAngleString(
                    args.getString(0),
                    HexDir.fromString(args.getString(1))
            ));
            default -> throw new LuaException("Too many arguments");
        });
    }

    @LuaFunction("pushStack")
    public final void lua$pushStack(IArguments args, ILuaContext lua) throws LuaException {
        var allArgs = args.getAll();
        doMainThreadTask(() -> {
            var newStack = new TreeList.TreeListBuilder<Iota>().addAll(getStack());
            for (Object arg : allArgs)
                newStack.addOne(deserializeIota(arg));

            setStack(newStack.result(), lua);
            return null;
        }, lua);
    }

    @LuaFunction("popStack")
    public final MethodResult lua$popStack(ILuaContext lua) throws LuaException {
        return waitChanges(() -> {
            var oldStack = getStack();
            if (oldStack.isEmpty()) return MethodResult.of((Object) null); //To be on par with table.remove actually

            setStack(oldStack.tail(), lua);

            return MethodResult.of(
                    serializeIota(oldStack.last())
            );
        });
    }

    @LuaFunction("getStack")
    public final MethodResult lua$getStack() throws LuaException {
        return waitChanges(() -> {
            var stackSeq = new ArrayList<>();
            getStack().foreach(iota ->
                    stackSeq.add(serializeIota(iota)));

            return MethodResult.of(stackSeq);
        });
    }

    @LuaFunction("setStack")
    public final void lua$setStack(Map<?, ?> luaIotasSeq, ILuaContext lua) throws LuaException {
        doMainThreadTask(() -> {
            var stack = new TreeList.TreeListBuilder<Iota>();

            double i = 1.0;
            while (true) {
                var luaIota = luaIotasSeq.get(i++);
                if (luaIota == null) break;
                stack.addOne(deserializeIota(luaIota));
            }

            setStack(stack.result(), lua);
            return null;
        }, lua);
    }

    @LuaFunction("getRavenmind")
    public final MethodResult lua$getRavenmind() throws LuaException {
        return waitChanges(() -> MethodResult.of(
                serializeIota(getRavenmind())
        ));
    }

    @LuaFunction("setRavenmind")
    public final void lua$setRavenmind(Object iota, ILuaContext lua) throws LuaException {
        doMainThreadTask(() -> {
            setRavenmind(deserializeIota(iota));
            return null;
        }, lua);
    }

    @LuaFunction("clear")
    public final void lua$clear(ILuaContext lua) throws LuaException {
        doMainThreadTask(() -> {
            var image = vm.getImage();
            image = image.copy(
                    TreeList.empty(), //clear stack
                    0, //clear parenthesized count
                    TreeList.empty(), //clear parenthesized iotas
                    false, //cancel escape
                    false, //cancel simulate
                    image.getOpsConsumed(), //keep used ops
                    Map.of() //clear userdata
            );
            vm.setImage(image);

            return null;
        }, lua);
    }


    //Helpers

    public final AtomicInteger cast$remaining = new AtomicInteger(HexCCConfig.MAX_CASTS_PER_TICK);
    public MethodResult cast(Iota iota) throws LuaException {

        synchronized (cast$remaining) {
            if (cast$remaining.get() <= 0)
                return MethodResult.yield(null, (ignored) -> cast(iota));
            //No need to use atomic operation other than brevity
            cast$remaining.decrementAndGet();
        }

        needsUpdate = true;
        var level = env.getWorld();

        if (iota instanceof ListIota listIota)
            vm.queueExecuteAndWrapIotas(listIota.getList(), level);
        else
            vm.queueExecuteAndWrapIota(iota, level);

        if (env instanceof IComputerBasedCastEnv attachment) {
            var mishap = attachment.getLastMishap();
            if (mishap != null) {
                cast$exhaust();
                try {
                    var msgComponent = mishap.getMishap().errorMessageWithName(env, mishap.getErrorCtx());
                    if (msgComponent != null) {
                        var msgString = LanguageWorkaround.getEnglishComponentString.apply(msgComponent);
                        throw new LuaException(msgString);
                    } else
                        throw new LuaException(null);
                } finally {
                    attachment.clearMishap();
                    attachment.getRevealBuffer().clear();
                }
            }
            return MethodResult.of(attachment.dumpRevealBuffer().toArray());
        }

        HexCC.LOGGER.warn("Used cast() in environment without IComputerBasedCastEnv attachment.");
        return MethodResult.of("Used cast() in environment without IComputerBasedCastEnv attachment.");
    }

    public void cast$exhaust() {
        //Exhaust cast() limit on mishap
        if (HexCCConfig.STUMBLE_ON_MISHAP) cast$remaining.set(0);
    }

    public TreeList<Iota> getStack() {
        return vm.getImage().getStack();
    }

    public void setStack(TreeList<Iota> newStack, ILuaContext lua) throws LuaException {
        var image = vm.getImage();
        if (IotaType.isTooLargeToSerialize(newStack)) doMishap(new MishapStackSize(), lua);
        image = image.copy(newStack, image.getParenCount(), image.getParenthesized(), image.getEscapeNext(), image.getSimulateNext(), image.getOpsConsumed(), image.getComponents());
        vm.setImage(image);
        recalculateStackSize();
    }

    public Iota getRavenmind() {
        var iota = vm.getImage().getComponent(HexImageComponents.RAVENMIND.get());
        return iota != null ? iota : new NullIota();
    }

    public void setRavenmind(Iota ravenmind) {
        var image = vm.getImage();
        vm.setImage(
                ravenmind.getType() == HexIotaTypes.NULL.get() ?
                    image.withoutComponent(HexImageComponents.RAVENMIND.get()) :
                    image.withComponent(HexImageComponents.RAVENMIND.get(), ravenmind)
        );
    }

    static Mishap.Context NULL_MISHAP_CTX = new Mishap.Context(null, null);
    public void doMishap(Mishap mishap, ILuaContext lua) throws LuaException {

        cast$exhaust();

        //Send out a task to perform side effects
        doMainThreadTask(() -> {
            vm.performSideEffects(List.of(new OperatorSideEffect.DoMishap(mishap, NULL_MISHAP_CTX)));
            return null;
        }, lua);

        //Throw error meanwhile
        var msgComponent = mishap.errorMessageWithName(env, NULL_MISHAP_CTX);
        if (msgComponent != null) {
            //Getting a message is expected to be thread safe
            var msgString = LanguageWorkaround.getEnglishComponentString.apply(msgComponent);
            throw new LuaException(msgString);
        } else
            throw new LuaException(null);
    }


    //Lua partial execution blocking implementation

    protected final AtomicBoolean needsWait = new AtomicBoolean(false);

    /**
     * Yields if some method has unresolved main thread changes, else runs {@code then}.<p>
     * Used to make method usage more responsive while also addressing race conditions.
     * @param then code to run after changes.
     * @return result of {@code then} or {@linkplain MethodResult#yield}.
     */
    public MethodResult waitChanges(Callable<MethodResult> then) throws LuaException {
        synchronized (needsWait) {
            if (needsWait.get())
                return MethodResult.yield(null, ignored -> this.waitChanges(then));

            try {
                return then.call();
            } catch (LuaException luaException) {
                throw luaException;
            } catch (Exception unreachable) {
                throw new RuntimeException(unreachable);
            }
        }
    }

    /**
     * Helper wrapper method that adds {@code needsWait} handling and enqueues {@code task} on main thread.<p>
     * Useful for methods that don't need the result of {@code task}.
     * @param task task to execute on main thread.
     */
    public void doMainThreadTask(Callable<Void> task, ILuaContext lua) throws LuaException {
        synchronized (needsWait) {
            lua.issueMainThreadTask(() -> {
                try {
                    task.call();
                } catch (LuaException e) {
                    throw e;
                } catch (Exception unreachable) {
                    throw new RuntimeException(unreachable);
                } finally {
                    needsWait.set(false);
                }
                return new Object[0];
            });
            needsWait.set(true);
        }
    }

    public Object serializeIota(Iota iota) {
        return IotaRepresentable.getLuaRepresentation(iota);
    }

    public Iota deserializeIota(Object iotaRepresentable) {
        var iota = IotaRepresentable.getIotaRepresentation(iotaRepresentable, true);
        return IotaPermit.validateIota(iota, env.getWorld());
    }

    public void recalculateStackSize() {
        totalStackSize = 0;
        for (Iota iota : vm.getImage().getStack()) {
            totalStackSize += iota.size();
        }
    }
}
