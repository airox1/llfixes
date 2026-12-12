package lljeiae2;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

// JEI "+" button for the AE2 ME Crafting Terminal. AE2 19.x on 1.21.1 only ships EMI/REI transfer.
@JeiPlugin
public final class LLJeiAe2Plugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("llfixes", "ae2_crafting_transfer");
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration reg) {
        if (!ModList.get().isLoaded("ae2")) return;
        try {
            reg.addRecipeTransferHandler(new CraftingTermTransfer(reg.getTransferHelper()), RecipeTypes.CRAFTING);
        } catch (Throwable t) {
            System.out.println("[llfixes/jei-ae2] skipped: " + t);
        }
        try {
            reg.addUniversalRecipeTransferHandler(new PatternEncodingTransfer(reg.getTransferHelper()));
        } catch (Throwable t) {
            System.out.println("[llfixes/jei-ae2] pattern transfer skipped: " + t);
        }
    }
}
