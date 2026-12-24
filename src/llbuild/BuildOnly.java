package llbuild;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import com.mojang.brigadier.Command;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

// Build-only blocks (Marks design 5.3, plan step 13). The Builder sells llfixes:build_only_block; placing one marks its
// position. A marked position can be placed and mined by a player by hand, and nothing else:
// - right-click use is cancelled (doors, trapdoors and fence gates still open), and so are tools, bone meal and items used on it;
// - whatever breaks it drops the wrapper item again, never the normal block (Block.getDrops, see mixin);
// - fake players (Create deployers and other machines), explosions, pistons, mobs, endermen, fire and fluids can't take it;
// - Create contraptions can't carry it, Create drills and saws skip it;
// - random ticks are skipped (no oxidizing, spreading, decaying or melting).
public final class BuildOnly {
    private BuildOnly() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("llfixes");
    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "llfixes");
    public static final DeferredItem<BuildOnlyItem> ITEM = ITEMS.register("build_only_block", () -> new BuildOnlyItem(new Item.Properties()));
    public static final Supplier<AttachmentType<BuildMarks>> MARKS = ATTACHMENTS.register("build_marks",
            () -> AttachmentType.builder(BuildMarks::new).serialize(BuildMarks.SERIALIZER).build());

    static void log(String s) { System.out.println("[llfixes/build] " + s); }

    public static void init(IEventBus modBus) {
        ITEMS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(BuildOnly::createCompat));
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGH, BuildOnly::onRightClick);
        bus.addListener(BuildOnly::onToolChange);
        bus.addListener(BuildOnly::onBonemeal);
        bus.addListener(EventPriority.HIGH, BuildOnly::onBreak);
        bus.addListener(EventPriority.LOWEST, BuildOnly::onBroken);
        bus.addListener(EventPriority.LOWEST, BuildOnly::onDrops);
        bus.addListener(BuildOnly::onExplode);
        bus.addListener(BuildOnly::onMobBreak);
        bus.addListener(BuildOnly::onPiston);
        bus.addListener(EventPriority.LOWEST, true, BlockEvent.EntityPlaceEvent.class, BuildOnly::onPlaced);
        bus.addListener(BuildOnly::onCommands);
    }

    // ---- marks ----
    static String idOf(Block b) { return BuiltInRegistries.BLOCK.getKey(b).toString(); }

    private static BuildMarks marksAt(Level l, BlockPos p, boolean create) {
        if (l == null || l.isClientSide || !l.isLoaded(p)) return null;
        LevelChunk c = l.getChunkAt(p);
        if (!create && !c.hasData(MARKS)) return null;
        return c.getData(MARKS);
    }

    public static boolean isMarked(Level l, BlockPos p, BlockState s) {
        BuildMarks m = marksAt(l, p, false);
        if (m == null || m.map.isEmpty()) return false;
        String id = m.map.get(p.asLong());
        return id != null && id.equals(idOf(s.getBlock()));
    }

    public static boolean isMarked(Level l, BlockPos p) {
        BuildMarks m = marksAt(l, p, false);
        if (m == null || m.map.isEmpty() || !m.map.containsKey(p.asLong())) return false;
        return isMarked(l, p, l.getBlockState(p));
    }

    static boolean isMarkedAny(LevelAccessor a, BlockPos p) { return a instanceof Level l && isMarked(l, p); }

    private static void setMark(Level l, BlockPos p, String id) {
        BuildMarks m = marksAt(l, p, id != null);
        if (m == null) return;
        boolean changed = id == null ? m.map.remove(p.asLong()) != null : !id.equals(m.map.put(p.asLong(), id));
        if (changed) l.getChunkAt(p).setUnsaved(true);
    }

    static void unmark(Level l, BlockPos p) { setMark(l, p, null); }

    // A placement in progress: the marks it adds, so a cancelled placement takes them back.
    private static Level placeLevel;
    private static final List<BlockPos> placed = new ArrayList<>();

    static void beginPlace(Level l) { placeLevel = l; placed.clear(); }

    static void markPlaced(Level l, BlockPos p, Block b) {
        setMark(l, p, idOf(b).intern());
        placed.add(p.immutable());
    }

    // ---- what drops from a marked position (Block.getDrops mixin) ----
    public static List<ItemStack> convertDrops(BlockState state, Level level, BlockPos pos, List<ItemStack> drops) {
        if (!(state.getBlock().asItem() instanceof BlockItem) || !isMarked(level, pos, state)) return drops;
        Item own = state.getBlock().asItem();
        int n = 0;
        for (ItemStack d : drops) if (d.is(own)) n += d.getCount();
        if (n == 0 && !secondaryPart(state)) n = 1;
        List<ItemStack> out = new ArrayList<>();
        while (n > 0) {
            int k = Math.min(n, 64);
            out.add(BuildOnlyItem.of(state.getBlock(), k));
            n -= k;
        }
        return out;
    }

    private static boolean secondaryPart(BlockState s) {
        return s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
    }

    // ---- events ----
    static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        Level l = e.getLevel();
        BlockPos p = e.getPos();
        if (l.isClientSide || !isMarked(l, p)) return;
        Block b = l.getBlockState(p).getBlock();
        if (!(b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock)) e.setUseBlock(TriState.FALSE);
        ItemStack held = e.getItemStack();
        if (!held.isEmpty() && !(held.getItem() instanceof BlockItem) && !(held.getItem() instanceof BuildOnlyItem)) e.setUseItem(TriState.FALSE);
    }

    static void onToolChange(BlockEvent.BlockToolModificationEvent e) {
        if (isMarkedAny(e.getLevel(), e.getPos())) e.setCanceled(true);
    }

    static void onBonemeal(BonemealEvent e) {
        if (isMarked(e.getLevel(), e.getPos(), e.getState())) e.setCanceled(true);
    }

    static void onBreak(BlockEvent.BreakEvent e) {
        if (e.getPlayer() instanceof FakePlayer && isMarkedAny(e.getLevel(), e.getPos())) e.setCanceled(true);
    }

    static void onBroken(BlockEvent.BreakEvent e) {
        // Creative breaking drops nothing, so the mark goes here; otherwise it goes with the drops.
        if (!e.isCanceled() && e.getPlayer() != null && e.getPlayer().isCreative() && e.getLevel() instanceof Level l) unmark(l, e.getPos());
    }

    static void onDrops(BlockDropsEvent e) {
        ServerLevel l = e.getLevel();
        BlockPos p = e.getPos();
        if (!isMarked(l, p, e.getState())) return;
        e.getDrops().removeIf((ItemEntity it) -> !(it.getItem().getItem() instanceof BuildOnlyItem));
        e.setDroppedExperience(0);
        unmark(l, p);
    }

    static void onExplode(ExplosionEvent.Detonate e) {
        Level l = e.getLevel();
        if (!l.isClientSide) e.getAffectedBlocks().removeIf(p -> isMarked(l, p));
    }

    static void onMobBreak(LivingDestroyBlockEvent e) {
        if (isMarked(e.getEntity().level(), e.getPos(), e.getState())) e.setCanceled(true);
    }

    static void onPiston(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof Level l) || l.isClientSide) return;
        PistonStructureResolver r = e.getStructureHelper();
        if (r == null || !r.resolve()) return;
        for (BlockPos p : r.getToPush()) if (isMarked(l, p)) { e.setCanceled(true); return; }
        for (BlockPos p : r.getToDestroy()) if (isMarked(l, p)) { e.setCanceled(true); return; }
    }

    static void onPlaced(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof Level l) || l.isClientSide) return;
        List<BlockSnapshot> snaps = e instanceof BlockEvent.EntityMultiPlaceEvent m ? m.getReplacedBlockSnapshots() : List.of(e.getBlockSnapshot());
        boolean ours = placeLevel == l;
        if (e.isCanceled()) {
            if (ours) for (BlockPos p : placed) unmark(l, p);
        } else {
            // A mark whose block was gone before this placement is stale: drop it, so a normal block placed there stays normal.
            for (BlockSnapshot s : snaps) {
                BlockPos p = s.getPos();
                BuildMarks m = marksAt(l, p, false);
                if (m == null) continue;
                String id = m.map.get(p.asLong());
                if (id != null && !(ours && placed.contains(p)) && !id.equals(idOf(s.getState().getBlock()))) unmark(l, p);
            }
        }
        if (ours) { placeLevel = null; placed.clear(); }
    }

    // /llbuild check: says whether the block you look at is build-only (ops, for testing).
    static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("llbuild").requires(s -> s.hasPermission(2))
                .then(Commands.literal("check").executes(c -> {
                    ServerPlayer pl = c.getSource().getPlayerOrException();
                    HitResult h = pl.pick(6, 0, false);
                    if (!(h instanceof BlockHitResult bh) || h.getType() != HitResult.Type.BLOCK) {
                        c.getSource().sendFailure(Component.literal("Look at a block first."));
                        return 0;
                    }
                    BlockPos p = bh.getBlockPos();
                    BlockState s = pl.level().getBlockState(p);
                    boolean m = isMarked(pl.level(), p, s);
                    c.getSource().sendSuccess(() -> Component.literal(idOf(s.getBlock()) + " at " + p.toShortString() + (m ? " is build-only." : " is a normal block.")), false);
                    return Command.SINGLE_SUCCESS;
                })));
    }


    // ---- Create: contraptions may not carry a marked block (Create's movement check API, found by name) ----
    static void createCompat() {
        if (!ModList.get().isLoaded("create")) return;
        for (String cn : new String[] {"com.simibubi.create.api.contraption.BlockMovementChecks", "com.simibubi.create.content.contraptions.BlockMovementChecks"}) {
            try {
                Class<?> c = Class.forName(cn);
                Method reg = null;
                for (Method m : c.getMethods()) if (m.getName().equals("registerMovementAllowedCheck") && m.getParameterCount() == 1) reg = m;
                if (reg == null) continue;
                Class<?> iface = reg.getParameterTypes()[0];
                Method call = null;
                for (Method m : iface.getMethods()) if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())) call = m;
                if (call == null || !call.getReturnType().isEnum()) continue;
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object fail = Enum.valueOf((Class) call.getReturnType(), "FAIL");
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object pass = Enum.valueOf((Class) call.getReturnType(), "PASS");
                Object check = Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[] {iface}, (proxy, m, a) -> {
                    if (m.getDeclaringClass() == Object.class) {
                        return switch (m.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == a[0];
                            default -> "llfixes build-only check";
                        };
                    }
                    if (a != null && a.length == 3 && a[0] instanceof BlockState s && a[1] instanceof Level l && a[2] instanceof BlockPos p) return isMarked(l, p, s) ? fail : pass;
                    return pass;
                });
                reg.invoke(null, check);
                log("Create movement check registered (" + cn + ")");
                return;
            } catch (Throwable t) {
                log("Create movement check not registered with " + cn + ": " + t);
            }
        }
        log("Create is loaded but its movement check API was not found: contraptions are not stopped from carrying build-only blocks");
    }
}
