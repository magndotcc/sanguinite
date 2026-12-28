import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.commands.*;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.server.packs.resources.*;
import net.minecraft.server.permissions.*;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Records what vanilla's server suggests for the start of every selector below: suggest_selectors.tsv.
 * First the names it chose from (P player, E entity type, T entity type tag), then one line a case:
 * C, permission level, what was typed, start, end, the suggestions with spaces between them.
 */
public class SuggestOracle {
    /** Never started, not even made: score holders are only suggested where there is a server. */
    static final MinecraftServer SERVER = bare();
    static MinecraftServer bare() {
        try {
            var f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (MinecraftServer) ((sun.misc.Unsafe) f.get(null)).allocateInstance(net.minecraft.server.dedicated.DedicatedServer.class);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static final List<String> PLAYERS = List.of("Alex", "Bob_the.Builder", "steve", "Zoë");

    record Asker(int rank, HolderLookup.Provider lookups) implements SuggestionContext {
        public PermissionSet permissions() { return LevelBasedPermissionSet.forLevel(PermissionLevel.byId(rank)); }
        public FeatureFlagSet enabledFeatures() { return FeatureFlags.VANILLA_SET; }
        public Collection<String> onlinePlayerNames() { return PLAYERS; }
        public Collection<String> allTeams() { return List.of("red_team"); }
        public Stream<Identifier> availableSounds() { return Stream.empty(); }
        public Stream<Identifier> availablePostEffects() { return Stream.empty(); }
        public MinecraftServer server() { return SERVER; }
        public Level level() { return null; }
        public Set<ResourceKey<Level>> levels() { return Set.of(); }
        public Entity entity() { return null; }
        public Vec3 position() { return Vec3.ZERO; }
        public HolderLookup.Provider holderLookups() { return lookups; }
        public CompletableFuture<Suggestions> suggestObjectiveNames(CommandContext<?> c, SuggestionsBuilder b) { return b.buildFuture(); }
        public CompletableFuture<Suggestions> customSuggestion(CommandContext<?> c) { return Suggestions.empty(); }
        public <E> CompletableFuture<Suggestions> suggestRegistryElements(CommandContext<?> c, ResourceKey<? extends Registry<? extends E>> k,
            ElementSuggestionType t, SuggestionsBuilder b, Predicate<E> f) { return Suggestions.empty(); }
    }

    static final String[] SELECTORS = {
        "@e[type=cow,limit=2,sort=nearest]", "@e[type=!minecraft:cow,type=!#raiders,type=#minecraft:arrows]", "@e[ type = ! # skeletons , tag = a ]",
        "@a[gamemode=creative,team=red_team,name=\"a b\"]", "@a[gamemode=!survival,gamemode=!cre", "@a[gamemode=xyz", "@e[type=ghast_",
        "@p[distance=..5,level=3..,x=1,y=2.5,z=-3,dx=1,dy=2,dz=3]", "@s[limit=1]", "@s[sort=random]", "@s[x_rotation=-10..10,y_rotation=3]",
        "@r[sort=furthest,limit=0]", "@r[sort=near", "@e[sort= arb", "@n[nbt={a:1b,b:\"x y\"},tag=!b,tag=]", "@e[nbt={a:[I;1", "@e[nbt=!{a:1},nbt=x",
        "@a[scores={foo=1..2,bar=..3},scores={}]", "@a[scores={foo", "@a[advancements={minecraft:story/root=true,a:b={c=false,d=true}},advancements=1]",
        "@e[predicate=!foo:bar,predicate=a]", "@e[name=!x,name=!'y z',name=q]", "@e[name=\"abc", "@e[name=\"a\\bc\"]", "@e[bogus=1]", "@e[TYPE=cow]", "@e[Ty",
        "@e[type]", "@e[type cow]", "@e[limit=1 sort=nearest]", "@e[type=cow]x", "@e[type=cow]]", "@e[,]", "@e[type=cow,,", "@e[type=cow,]", "@e[type=cow, ]x", "@e[ ]x", "@e[]", "@x", "@@", "@e[distance=-1]",
        "@e[level=-2]", "@e[limit=9999999999]", "@e[x=a]", "@e[type=minecraft:nothing]", "@e[type=a:b:c]", "@e[type=#a:b:c]", "@e[type=#raiders,type=#raiders]",
        "@e[type=!cow,type=pig]", "@e[type=!cow,type=!pig]", "@e[type=player]", "@e[type=!#", "@e[type=#min", "@e[type=!min", "@e[type=!#minecraft:r", "@e[type=#mine:", "@e[type=!SKEL", "@e[type=Minecraft:C",
        "@e[type=undead", "@e[type=boat", "@e[type=/", "@e[type=!!cow", "@e[type=##", "@e[team=!a,team=!b,team=c]", "@e[team=!,team=]", "@e[name=]", "@e[tag=\"a\"]", "@e[advancements={}]", "@a[level=1,level=2]",
        "@e[distance=1,x_rotation=1..,limit=3,sort=random,scores={},advancements={},team=a,name=b,level=1,gamemode=creative,x=1,y=1,z=1,dx=1,dy=1,dz=1,y_rotation=1,type=pig,",
        "Alex", "steve", "STE", "zo", "Zoë", "builder", "the", ".", "_", "\"Alex\"", "\"Al", "'bob", "*", "dd12be42-52a9-4a91-a8a1-11c01849e498", "NameThatIsLongerThanSixteen", "é", "@é", "@e[é", "@e[name=\"é\",", "@e[type=é", "@e[\u2003type=c",
    };
    // entities, one entity, players, one player, score holders, one score holder, something after a selector that has spaces
    static final String[] BEFORE = { "execute as ", "data get entity ", "msg ", "spectate @s ", "scoreboard players reset ", "scoreboard players get ", "ban ", "execute as @e[name=\"q w\"] at " };

    // Which literals somebody without the right to them is told.
    static final List<String> LITERALS = List.of("", "e", "ex", "op", "time ", "execute ", "execute a", "execute as @s ", "execute as @s a", "me", "MS", "x", "msg", "execute as @e[name=\"a b\"] a");

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var packs = new WorldLoader.PackConfig(ServerPacksSource.createVanillaTrustedRepository(), WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
        var resources = packs.getSecond();
        TagLoader.loadTagsForExistingRegistries(resources, RegistryLayer.createRegistryAccess().getLayer(RegistryLayer.STATIC)).forEach(Registry.PendingTags::apply);
        var lookups = VanillaRegistries.createWorldLookup();
        var box = Commands.createVanilla(Commands.CommandSelection.ALL, Commands.createValidationContext()).suggestionBox();
        var out = new ArrayList<String>();
        for (String p : PLAYERS) out.add("P\t" + p);
        for (Identifier id : BuiltInRegistries.ENTITY_TYPE.keySet()) out.add("E\t" + id);
        BuiltInRegistries.ENTITY_TYPE.getTags().forEach(t -> out.add("T\t" + t.key().location()));
        var seen = new LinkedHashSet<String>();
        for (String b : BEFORE) for (String s : SELECTORS) for (int n = 0; n <= s.length(); n++) seen.add(b + s.substring(0, n));
        seen.addAll(LITERALS);
        for (int level : new int[] {4, 0}) for (String line : seen) {
            Suggestions s = box.parse(new StringReader(line), new Asker(level, lookups)).computeSuggestions().join();
            var texts = new ArrayList<String>();
            for (Suggestion x : s.getList()) {
                // On the wire every suggestion has the common range.
                if (!x.getRange().equals(s.getRange())) throw new IllegalStateException(line);
                if (x.getText().contains(" ") || x.getText().contains("\t")) { texts.add(x.getText().replace(" ", "\\_")); } else texts.add(x.getText());
            }
            out.add("C\t" + level + "\t" + line + "\t" + s.getRange().getStart() + "\t" + s.getRange().getEnd() + "\t" + String.join(" ", texts));
        }
        Files.write(Path.of(a[0]), out);
    }
}
