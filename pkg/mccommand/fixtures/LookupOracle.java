import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Dumps registry names, tags and block properties of vanilla 26.4.1 for mccommand conformance lookup. */
public class LookupOracle {
    static <T extends Comparable<T>> void dumpProp(Property<T> p, String bid, BufferedWriter w) throws IOException {
        for (T v : p.getPossibleValues()) {
            w.write(bid + "\t" + p.getName() + "\t" + p.getName(v) + "\n");
        }
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        HolderLookup.Provider world = VanillaRegistries.createWorldLookup();
        try (BufferedWriter w = Files.newBufferedWriter(out.resolve("resources.tsv"), StandardCharsets.UTF_8)) {
            world.listRegistries().forEach(reg -> {
                String registry = reg.key().identifier().toString();
                try {
                    reg.listElementIds().forEach(k -> {
                        try {
                            w.write(registry + "\tentry\t" + k.identifier() + "\n");
                        } catch (IOException e) { throw new UncheckedIOException(e); }
                    });
                    reg.listTagIds().forEach(k -> {
                        try {
                            w.write(registry + "\ttag\t" + k.location() + "\n");
                        } catch (IOException e) { throw new UncheckedIOException(e); }
                    });
                } catch (Exception e) {
                    System.err.println("registry " + registry + ": " + e);
                }
            });
        } catch (UncheckedIOException e) { throw e.getCause(); }
        // static builtin registries too (some command lookups use BuiltInRegistries)
        try (BufferedWriter w = Files.newBufferedWriter(out.resolve("resources.tsv"), StandardCharsets.UTF_8, StandardOpenOption.APPEND)) {
            for (var entry : BuiltInRegistries.REGISTRY.entrySet()) {
                String registry = entry.getKey().identifier().toString();
                Registry<?> reg = entry.getValue();
                for (var id : reg.keySet()) {
                    w.write(registry + "\tentry\t" + id + "\n");
                }
            }
        }
        try (BufferedWriter w = Files.newBufferedWriter(out.resolve("blockprops.tsv"), StandardCharsets.UTF_8)) {
            for (Identifier id : BuiltInRegistries.BLOCK.keySet()) {
                Block b = BuiltInRegistries.BLOCK.getValue(id);
                if (b == null) continue;
                String bid = id.toString();
                for (Property<?> p : b.getStateDefinition().getProperties()) {
                    dumpProp(p, bid, w);
                }
            }
        }
    }
}
