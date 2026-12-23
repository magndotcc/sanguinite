// Writes every game event with its vibration frequency and radius: `Events OUT`. Input of gen_tables.py.
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import java.nio.file.*;
public class Events { public static void main(String[] a) throws Exception {
 net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
 var sb=new StringBuilder();
 for (var e: BuiltInRegistries.GAME_EVENT){ var h=BuiltInRegistries.GAME_EVENT.wrapAsHolder(e); sb.append(BuiltInRegistries.GAME_EVENT.getKey(e)).append(' ').append(VibrationSystem.getGameEventFrequency(h)).append(' ').append(e.notificationRadius()).append('\n'); }
 Files.writeString(Path.of(a[0]), sb.toString());
}}
