package lljeiae2;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import appeng.integration.modules.itemlists.CraftingHelper;
import appeng.menu.me.items.CraftingTermMenu;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;

// Same logic as AE2's own EMI handler: map the recipe onto the 3x3 grid, then let AE2's
// CraftingHelper send its FillCraftingGridFromRecipePacket. Ctrl+click = also queue missing items for autocrafting.
final class CraftingTermTransfer implements IRecipeTransferHandler<CraftingTermMenu, RecipeHolder<CraftingRecipe>> {
    private final IRecipeTransferHandlerHelper helper;

    CraftingTermTransfer(IRecipeTransferHandlerHelper helper) {
        this.helper = helper;
    }

    @Override
    public Class<? extends CraftingTermMenu> getContainerClass() {
        return CraftingTermMenu.class;
    }

    @Override
    public Optional<MenuType<CraftingTermMenu>> getMenuType() {
        return Optional.of(CraftingTermMenu.TYPE);
    }

    @Override
    public RecipeType<RecipeHolder<CraftingRecipe>> getRecipeType() {
        return RecipeTypes.CRAFTING;
    }

    @Override
    public IRecipeTransferError transferRecipe(CraftingTermMenu menu, RecipeHolder<CraftingRecipe> holder,
            IRecipeSlotsView slots, Player player, boolean maxTransfer, boolean doTransfer) {
        CraftingRecipe recipe = holder.value();
        if (!recipe.canCraftInDimensions(3, 3)) {
            return helper.createUserErrorWithTooltip(Component.literal("Recipe is larger than 3x3"));
        }
        Map<Integer, Ingredient> grid = toGrid(recipe);
        if (grid.isEmpty()) {
            return helper.createInternalError();
        }
        CraftingTermMenu.MissingIngredientSlots missing = menu.findMissingIngredients(grid);
        if (missing.missingSlots().size() == grid.size()) {
            return helper.createUserErrorWithTooltip(Component.literal("No matching items in the network or your inventory"));
        }
        if (doTransfer) {
            CraftingHelper.performTransfer(menu, holder.id(), recipe, Screen.hasControlDown());
        }
        return null;
    }

    private static Map<Integer, Ingredient> toGrid(CraftingRecipe recipe) {
        NonNullList<Ingredient> ings = recipe.getIngredients();
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
        Map<Integer, Ingredient> grid = new HashMap<>(ings.size());
        for (int i = 0; i < ings.size(); i++) {
            Ingredient ing = ings.get(i);
            if (ing.isEmpty()) continue;
            grid.put((i / width) * 3 + (i % width), ing);
        }
        return grid;
    }
}
