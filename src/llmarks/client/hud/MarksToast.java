package llmarks.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;

// A Marks toast in the vanilla toast system. ToastArt draws it; the ToastComponent mixin places and moves it.
public final class MarksToast implements Toast {
    final ToastData data;
    private long holdFrom; // restarts when a same-kind toast is merged into this one

    MarksToast(ToastData data) {
        this.data = data;
    }

    void merged(ToastData d) {
        data.title = d.title;
        data.text = d.text;
        data.icon = d.icon;
        data.item = d.item;
        data.count = d.count;
        holdFrom = -1;
    }

    @Override
    public Object getToken() {
        return data.mergeKey == null ? NO_TOKEN : data.mergeKey;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent component, long sinceVisible) {
        boolean landed = ToastEngine.landed(this);
        if (holdFrom < 0) holdFrom = sinceVisible;
        long since = landed ? sinceVisible : -1;
        McCanvas c = ToastEngine.canvas(g);
        ToastArt.render(c, data, since);
        double hold = data.holdMs * component.getNotificationDisplayTimeMultiplier();
        return landed && sinceVisible - holdFrom >= hold ? Visibility.HIDE : Visibility.SHOW;
    }

    static Minecraft mc() {
        return Minecraft.getInstance();
    }
}
