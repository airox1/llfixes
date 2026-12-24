package llmarks.client;

import llmarks.client.ui.ItemInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// ItemInfo from the game: names in the player's language, mod names, tooltips and tags of the real ItemStack.
final class McItemInfo implements ItemInfo {
    static final McItemInfo INSTANCE = new McItemInfo();

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return Items.AIR;
        return BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
    }

    @Override
    public boolean exists(String id) {
        return item(id) != Items.AIR;
    }

    @Override
    public String name(String id) {
        Item it = item(id);
        return it == Items.AIR ? id : new ItemStack(it).getHoverName().getString();
    }

    @Override
    public String mod(String id) {
        String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : "minecraft";
        return ModList.get().getModContainerById(ns).map(c -> c.getModInfo().getDisplayName()).orElse(ns);
    }

    @Override
    public List<String> tooltip(String id) {
        List<String> out = new ArrayList<>();
        Item it = item(id);
        if (it == Items.AIR) return out;
        Minecraft mc = Minecraft.getInstance();
        try {
            for (Component c : new ItemStack(it).getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.Default.NORMAL))
                out.add(c.getString());
        } catch (Throwable t) {
            out.add(name(id)); // some mods' tooltips need more than an empty stack
        }
        return out;
    }

    @Override
    public boolean tagMatches(String id, String text) {
        Item it = item(id);
        String q = text.toLowerCase(Locale.ROOT);
        return it.builtInRegistryHolder().tags().anyMatch(t -> t.location().toString().contains(q));
    }

    @Override
    public int maxStack(String id) {
        Item it = item(id);
        return it == Items.AIR ? 64 : new ItemStack(it).getMaxStackSize();
    }
}
