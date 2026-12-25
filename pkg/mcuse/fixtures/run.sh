#!/bin/bash
# Records what vanilla's own classes make of players using things: run.sh [GROUP ...]. NOBUILD=1 skips compiling. Never starts a server.
# It needs the classes of ../../mcentity/fixtures, which it compiles into its own folder.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcuse
ws=${RIG_WS:-$HOME/.cache/bmc-ws/mcuse-rig}
cls=$ws/classes
java=$here/../../../tools/java
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out"
if [ -z "${NOBUILD:-}" ]; then
mkdir -p "$ws/src"
cp "$here"/../../mcentity/fixtures/{Seeds,SeedAgent,Support,FakeLevel,RigLevel,Rig}.java "$ws/src"
# Our chunk source extends theirs, whose constructor is private.
sed -i 's/private FakeChunkSource()/protected FakeChunkSource()/' "$ws/src/FakeLevel.java"
# Loot is ours too, which every table gives the same.
sed -i 's/@Override \(public net.minecraft.server.ReloadableServerRegistries.Holder \)reloadableRegistries() {/@Override \1reloadableRegistries() { return UseLevel.LOOT; }\n        \1theirLoot() {/' "$ws/src/RigLevel.java"
# Spawn protection is the host's: only one block is ever protected here.
sed -i '0,/@Override public .*reloadableRegistries/s//@Override public boolean isUnderSpawnProtection(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p, net.minecraft.world.entity.player.Player q) { return p.equals(UseLevel.guarded); }\n        &/' "$ws/src/RigLevel.java"
grep -q isUnderSpawnProtection "$ws/src/RigLevel.java" || { echo "RigLevel.java has no place for isUnderSpawnProtection"; exit 1; }
grep -q UseLevel.LOOT "$ws/src/RigLevel.java" || { echo "RigLevel.java has no reloadableRegistries to replace"; exit 1; }
# The recipes of the vanilla data pack too, for WholeLevel.
sed -i 's/^        staticTags.forEach(Registry.PendingTags::apply);/&\n        files = resources;/; s/^    public static RegistryAccess worldAccess() {/    static net.minecraft.server.packs.resources.ResourceManager files;\n    static net.minecraft.world.item.crafting.RecipeManager recipes() {\n        List<HolderLookup.RegistryLookup<?>> known = new java.util.ArrayList<>();\n        worldAccess.listRegistries().forEach(known::add);\n        return new net.minecraft.world.item.crafting.RecipeManager(net.minecraft.resources.RegistryDataLoader.load(files, known, net.minecraft.resources.RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join());\n    }\n&/' "$ws/src/Support.java"
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$ws"/src/*.java "$here"/*.java > "$ws/javac.log" 2>&1 || { grep -v "^Note:" "$ws/javac.log"; exit 1; }
(cd "$cls" && python3 -I -c "
import zipfile
z = zipfile.ZipFile('$ws/agent.jar', 'w')
z.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nPremain-Class: mcentityfixtures.SeedAgent\n')
import glob
for f in glob.glob('mcentityfixtures/SeedAgent*.class'): z.write(f)
z.close()")
fi
cd "$ws"
exec "$java" -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:-OmitStackTraceInFastThrow -Xlog:disable --sun-misc-unsafe-memory-access=allow -Xmx1g -javaagent:"$ws/agent.jar" -cp "$cls:$cp" mcentityfixtures.Uses "$out" "$@" 2>&1 | grep -vE "INFO|main/WARN|Invalid recipe|^WARNING" | cut -c1-260 | head -"${LINES_MAX:-60}"
