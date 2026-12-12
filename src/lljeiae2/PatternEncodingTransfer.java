package lljeiae2;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import appeng.api.stacks.GenericStack;
import appeng.integration.modules.itemlists.EncodingHelper;
import appeng.menu.me.items.PatternEncodingTermMenu;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.transfer.IUniversalRecipeTransferHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;

// JEI "+" for the AE2 Pattern Encoding Terminal, any recipe type (same as AE2's EMI handler):
// 3x3 crafting recipes become crafting patterns, everything else a processing pattern.
final class PatternEncodingTransfer implements IUniversalRecipeTransferHandler<PatternEncodingTermMenu> {
    private final IRecipeTransferHandlerHelper helper;

    PatternEncodingTransfer(IRecipeTransferHandlerHelper helper) {
        this.helper = helper;
    }

    @Override
    public Class<? extends PatternEncodingTermMenu> getContainerClass() {
        return PatternEncodingTermMenu.class;
    }

    @Override
    public Optional<MenuType<PatternEncodingTermMenu>> getMenuType() {
        return Optional.of(PatternEncodingTermMenu.TYPE);
    }

    @Override
    public IRecipeTransferError transferRecipe(PatternEncodingTermMenu menu, Object recipe, IRecipeSlotsView slots,
            Player player, boolean maxTransfer, boolean doTransfer) {
        List<List<GenericStack>> inputs = new ArrayList<>();
        for (IRecipeSlotView slot : slots.getSlotViews(RecipeIngredientRole.INPUT)) {
            inputs.add(stacksOf(slot));
        }

        if (recipe instanceof RecipeHolder<?> holder && holder.value() instanceof CraftingRecipe crafting
                && EncodingHelper.isSupportedCraftingRecipe(crafting)) {
            if (!crafting.canCraftInDimensions(3, 3)) {
                return helper.createUserErrorWithTooltip(Component.literal("Recipe is larger than 3x3"));
            }
            if (doTransfer) {
                EncodingHelper.encodeCraftingRecipe(menu, holder, inputs, stack -> true);
            }
            return null;
        }

        inputs.removeIf(List::isEmpty);
        List<GenericStack> outputs = new ArrayList<>();
        for (IRecipeSlotView slot : slots.getSlotViews(RecipeIngredientRole.OUTPUT)) {
            List<GenericStack> s = stacksOf(slot);
            if (!s.isEmpty()) outputs.add(s.get(0));
        }
        if (inputs.isEmpty() || outputs.isEmpty()) {
            return helper.createUserErrorWithTooltip(Component.literal("Nothing to encode for this recipe"));
        }
        if (doTransfer) {
            EncodingHelper.encodeProcessingRecipe(menu, inputs, outputs);
        }
        return null;
    }

    private static List<GenericStack> stacksOf(IRecipeSlotView slot) {
        List<GenericStack> out = new ArrayList<>();
        for (ITypedIngredient<?> ing : slot.getAllIngredientsList()) {
            GenericStack gs = null;
            Optional<net.minecraft.world.item.ItemStack> item = ing.getItemStack();
            if (item.isPresent()) {
                if (!item.get().isEmpty()) gs = GenericStack.fromItemStack(item.get());
            } else {
                gs = ing.getIngredient(NeoForgeTypes.FLUID_STACK)
                        .filter(f -> !f.isEmpty())
                        .map(GenericStack::fromFluidStack)
                        .orElse(null);
            }
            if (gs != null) out.add(gs);
        }
        return out;
    }
}
