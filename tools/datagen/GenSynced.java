import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.packs.resources.*;
import com.mojang.serialization.DynamicOps;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public class GenSynced {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path root = Path.of(args[0]);
        Path outPath = Path.of(args[1]);
        PackLocationInfo info = new PackLocationInfo("vanilla", Component.literal("vanilla"), PackSource.BUILT_IN, Optional.empty());
        PackResources pack = new PathPackResources(info, root);
        try (CloseableResourceManager rm = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
            RegistryAccess.Frozen builtin = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            List<Registry.PendingTags<?>> pending = net.minecraft.tags.TagLoader.loadTagsForExistingRegistries(rm, builtin);
            for (var p : pending) p.apply();
            List<HolderLookup.RegistryLookup<?>> ctx = net.minecraft.tags.TagLoader.buildUpdatedLookups(builtin, pending);
            RegistryAccess.Frozen access = RegistryDataLoader.load(rm, ctx, RegistryDataLoader.SYNCHRONIZED_REGISTRIES, Runnable::run).get(300, TimeUnit.SECONDS);
            // check synchronized registries all present and order
            List<net.minecraft.core.Registry<?>> allRegs = new ArrayList<>();
            builtin.registries().forEach(e -> allRegs.add(e.value()));
            access.registries().forEach(e -> allRegs.add(e.value()));
            RegistryAccess combined = new RegistryAccess.ImmutableRegistryAccess(allRegs);
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, combined);
            LinkedHashMap<String, List<RegistrySynchronization.PackedRegistryEntry>> packed = new LinkedHashMap<>();
            RegistrySynchronization.packRegistries(ops, combined, Set.of(), (key, list) -> {
                packed.put(key.identifier().toString(), list);
            });
            DataOutputStream w = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(outPath.toFile())));
            w.writeInt(packed.size());
            for (var ent : packed.entrySet()) {
                byte[] nb = ent.getKey().getBytes(StandardCharsets.UTF_8);
                w.writeShort(nb.length); w.write(nb);
                List<RegistrySynchronization.PackedRegistryEntry> list = ent.getValue();
                w.writeInt(list.size());
                for (var e : list) {
                    byte[] idb = e.id().toString().getBytes(StandardCharsets.UTF_8);
                    w.writeShort(idb.length); w.write(idb);
                    if (e.data().isEmpty()) { w.writeInt(-1); continue; }
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    DataOutputStream bw = new DataOutputStream(bos);
                    NbtIo.writeAnyTag(e.data().get(), bw);
                    bw.flush();
                    byte[] db = bos.toByteArray();
                    w.writeInt(db.length); w.write(db);
                }
            }
            w.flush(); w.close();
            System.out.println("wrote " + packed.size() + " registries");
            for (var ent : packed.entrySet()) System.out.println("  " + ent.getKey() + " " + ent.getValue().size());
        }
    }
}
