// Vanilla's registries, tags and default item components, loaded from its own data pack as a starting server loads them.
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.level.WorldDataConfiguration;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.*;

import net.minecraft.world.flag.FeatureFlags;

final class Vanilla {
    static CloseableResourceManager resources;
    static RegistryAccess.Frozen access;
    /** The same with loot tables, predicates and number providers. */
    static HolderLookup.Provider reloadable;
    static net.minecraft.world.item.crafting.RecipeManager recipes;

    static RegistryAccess.Frozen load() {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var packs = new WorldLoader.PackConfig(ServerPacksSource.createVanillaTrustedRepository(), WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
        resources = packs.getSecond();
        var initial = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
        var lookups = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
        var world = RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        var layers = initial.replaceFrom(RegistryLayer.WORLD, world);
        var managers = ReloadableServerResources.loadResources(resources, layers, tags, FeatureFlags.DEFAULT_FLAGS,
            net.minecraft.commands.Commands.CommandSelection.DEDICATED, net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS, Runnable::run, Runnable::run).join();
        managers.updateComponentsAndStaticRegistryTags();
        access = layers.compositeAccess();
        reloadable = managers.fullRegistries().lookup();
        recipes = managers.getRecipeManager();
        recipes.finalizeRecipeLoading(FeatureFlags.DEFAULT_FLAGS);
        return access;
    }
}
