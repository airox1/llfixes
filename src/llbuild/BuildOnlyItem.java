package llbuild;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.BlockSnapshot;

// llfixes:build_only_block, the Builder's stock (design 5.3). One item for every block: custom_data {llbuild:{block:"<id>"}}
// says which. It is in no recipe and no tag (only c:hidden_from_recipe_viewers), so nothing crafts, smelts, burns or sells it.
// Using it places the real block and marks that position build-only; the rules for marked positions are in BuildOnly.
public final class BuildOnlyItem extends Item {
    public BuildOnlyItem(Properties p) {
        super(p);
    }

    public static Block blockOf(ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return null;
        CompoundTag t = cd.getUnsafe().getCompound("llbuild");
        ResourceLocation rl = ResourceLocation.tryParse(t.getString("block"));
        if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) return null;
        Block b = BuiltInRegistries.BLOCK.get(rl);
        return b.asItem() instanceof BlockItem ? b : null;
    }

    public static ItemStack of(Block b, int n) {
        ItemStack s = new ItemStack(BuildOnly.ITEM.get(), n);
        CompoundTag inner = new CompoundTag();
        inner.putString("block", BuiltInRegistries.BLOCK.getKey(b).toString());
        CompoundTag t = new CompoundTag();
        t.put("llbuild", inner);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }

    @Override
    public Component getName(ItemStack st) {
        Block b = blockOf(st);
        Component inner = b == null ? Component.translatable("item.llfixes.build_only_block.unknown") : new ItemStack(b).getHoverName();
        return Component.translatable("item.llfixes.build_only_block.of", inner);
    }

    @Override
    public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.llfixes.build_only_block.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        ItemStack wrap = ctx.getItemInHand();
        Block b = blockOf(wrap);
        if (b == null) return InteractionResult.FAIL;
        Level level = ctx.getLevel();
        BlockItem bi = (BlockItem) b.asItem();
        // Place through the block's own item, so slabs, doors, stairs and the rest place exactly as they normally do.
        ItemStack real = new ItemStack(bi, Math.max(1, wrap.getCount()));
        int before = real.getCount();
        BlockHitResult hit = new BlockHitResult(ctx.getClickLocation(), ctx.getClickedFace(), ctx.getClickedPos(), ctx.isInside());
        BlockPlaceContext pc = new BlockPlaceContext(level, ctx.getPlayer(), ctx.getHand(), real, hit);
        BlockPos at = pc.getClickedPos();
        BlockState[] was = null;
        int snap0 = level.capturedBlockSnapshots.size();
        if (!level.isClientSide && !level.captureBlockSnapshots) was = cube(level, at);
        InteractionResult r = bi.place(pc);
        if (!r.consumesAction()) return r;
        int used = before - real.getCount();
        if (used > 0) wrap.shrink(used);
        if (level.isClientSide) return r;
        BuildOnly.beginPlace(level);
        if (was == null) {
            List<BlockSnapshot> snaps = level.capturedBlockSnapshots;
            for (int i = snap0; i < snaps.size(); i++) {
                BlockPos p = snaps.get(i).getPos();
                if (level.getBlockState(p).is(b)) BuildOnly.markPlaced(level, p, b);
            }
        } else {
            int k = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                BlockState now = level.getBlockState(p);
                if (now.is(b) && now != was[k]) BuildOnly.markPlaced(level, p.immutable(), b);
                k++;
            }
        }
        return r;
    }

    private static BlockState[] cube(Level level, BlockPos at) {
        BlockState[] out = new BlockState[27];
        int k = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) out[k++] = level.getBlockState(p);
        return out;
    }

    // What the client draws for a wrapper stack: the real block's item (one per block, kept).
    private static final java.util.IdentityHashMap<Block, ItemStack> SHOWN = new java.util.IdentityHashMap<>();
    private static final ItemStack UNKNOWN = new ItemStack(Items.BRICKS);

    public static ItemStack shown(ItemStack st) {
        if (st == null || st.isEmpty() || st.getItem() != BuildOnly.ITEM.get()) return null;
        Block b = blockOf(st);
        if (b == null) return UNKNOWN;
        return SHOWN.computeIfAbsent(b, ItemStack::new);
    }
}
