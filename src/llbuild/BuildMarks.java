package llbuild;

import java.util.HashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

// The build-only positions of one chunk: packed BlockPos -> the block id that was placed there.
// The id is kept so a mark only counts while that same block is still there (a stale mark protects nothing).
public final class BuildMarks {
    final HashMap<Long, String> map = new HashMap<>();

    static final IAttachmentSerializer<ListTag, BuildMarks> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public BuildMarks read(IAttachmentHolder holder, ListTag tag, HolderLookup.Provider provider) {
            BuildMarks m = new BuildMarks();
            for (int i = 0; i < tag.size(); i++) {
                CompoundTag c = tag.getCompound(i);
                String b = c.getString("b");
                if (!b.isEmpty()) m.map.put(c.getLong("p"), b.intern());
            }
            return m;
        }

        @Override
        public ListTag write(BuildMarks m, HolderLookup.Provider provider) {
            ListTag out = new ListTag();
            m.map.forEach((p, b) -> {
                CompoundTag c = new CompoundTag();
                c.putLong("p", p);
                c.putString("b", b);
                out.add(c);
            });
            return out;
        }
    };
}
