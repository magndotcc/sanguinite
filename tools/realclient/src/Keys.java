import com.mojang.authlib.GameProfile;
import net.minecraft.network.chat.RemoteChatSession;
import net.minecraft.util.SignatureValidator;
import net.minecraft.world.entity.player.ProfilePublicKey;

/** The keys of the made-up session service: stand for Mojang's. */
final class Keys {
  static SignatureValidator service;

  static RemoteChatSession validate(RemoteChatSession.Data d, GameProfile p) {
    if (service == null) return null;
    try {
      return d.validate(p, service);
    } catch (ProfilePublicKey.ValidationException e) {
      return null;
    }
  }
}
