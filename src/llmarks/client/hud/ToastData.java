package llmarks.client.hud;

// One Marks toast as the server sent it ("toast" on the Marks link). The client only draws it.
public final class ToastData {
    public String kind = "info";   // marks_in | warning | info | bounty | streak
    public String icon = "coin";   // coin | target | flame | <item id>
    public String item;            // stall sale: the item that sold
    public int count = 1;
    public String title = "";
    public String text = "";
    public String mergeKey;
    public long holdMs = 5000;
    public int day, weekPos;       // streak toast
    public long reward;            // streak toast: "+n M" when text is empty
}
