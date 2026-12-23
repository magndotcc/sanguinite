// Prints fixed Minecraft 26.4.1 session-key and RSA-signature fixtures in hex, using the
// vanilla classes in /tmp/mc-oracle/classpath.txt.
// Run:
//   /usr/lib/jvm/java-25-openjdk-amd64/bin/java -cp "$(cat /tmp/mc-oracle/classpath.txt)" \
//       pkg/mccrypt/fixtures/Fixtures.java > pkg/mccrypt/fixtures/vectors.txt
import io.netty.channel.ChannelId;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.XECPrivateKey;
import java.security.spec.NamedParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.security.spec.XECPrivateKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import net.minecraft.util.SignatureValidator;
import net.minecraft.util.Signer;
import net.minecraft.util.crypto.PublicPeerInfo;
import net.minecraft.util.crypto.SessionCommonInfo;
import net.minecraft.util.crypto.SessionKeyExchange;
import net.minecraft.util.crypto.SessionKeys;
import net.minecraft.util.crypto.SigningCryptoUtils;
import net.minecraft.util.crypto.StreamCryptoUtils;

public class Fixtures {
  static final String S1_SCALAR = "2ab2a5d25b04dd74ca09a560002d67ee4230dcadfcd544917cf7a809786fa64b";
  static final String S1_DER = "302a300506032b656e03210001391208708e7135252d69237f6b854090f49a82dd4ba8bc5923e75e43ffd03c";
  static final String C1_SCALAR = "f83f66964290882527fb1b2c23987d7b0d4c4b03dc104b25ec3caf4ab2853205";
  static final String C1_DER = "302a300506032b656e0321003b3557be50978b09c25f40a72eb820a7279d371e0b261922406644738d614f22";
  static final String S2_SCALAR = "c0a6855d0f553a4aaf39beee32d06acc8eae9444d6485ec709a4308ba4675fb3";
  static final String S2_DER = "302a300506032b656e03210075a33560beada59ccc19be67bf45c577c1f20376a034fbc3ca95f2a6d13dc20c";

  static final String RSA1024_PRIV = "30820277020100300d06092a864886f70d0101010500048202613082025d02010002818100cd3a1383429ac0660f10102a3905d4546ed383cbd4bcb5938336f48a722f0ac7e5775c4044e65e84cf0fc09f213e43f6222421a2f590de572b11d453bbdb6d25f66b090bf73b064a7b317b007dd2285c97732fb59aab16b475e7cccf5bc05edc2c3f5a52e2ffee4ab3043aaccc9aa2eddbd69daca7e7f77563e2f679f0e90f3302030100010281800b12a71added1b94661ba7c39f700114cd25fc667303fb8809fc5d155b33ce911a806629d18ddc6bae005b943a66f1a3c613ccfccde3131c00e6e55ddf34e79e9bf3ba6910fa22afcc561778f63e287c37b45006a7809404f1e670b6f997200a82851fb9488345e56b7944d4a8a478269c1831c722600daa81fb357a61cb0a81024100f49407af08f01afea53601baf57495f4ff9f94ea513255755b02a026f867dc6f569872ce3c77b17fb093097524e9ef99d32052a1d84ce46aa55a77c89eae012f024100d6cf982eee0f93b3006a66ce62c83bef1bd7adb141ff733c5c191ca0b1181a0da9a90f04a225e420a13be299242229d69f630b61635b5c69c1982c0b25d1e93d02407b626a75ed066437eed4ce0ea961857d31b02a0a03a866e06b6769afff4536399cf00f8ae78a62ab4e42ff546fa8eccd276b79045900818323a3fe25e1975ad5024100c93b3c236a9c690edd2ad018336dc4c7a05b91b9664c39d5a7a956aa2a7c9b9b84fe7cb528793a965eb4ccf80d637bb2352a01b53ff08c47fe35e1bca7b75739024100e46f047e31c8cdd74a86febc32d1981610e564a385efa0fc84f1eec9f7419d6dd85273bb11ad5b4f0a36cc44c611fa543e75e4246e94c6d17046b197931fc3d7";
  static final String RSA1024_PUB = "30819f300d06092a864886f70d010101050003818d0030818902818100cd3a1383429ac0660f10102a3905d4546ed383cbd4bcb5938336f48a722f0ac7e5775c4044e65e84cf0fc09f213e43f6222421a2f590de572b11d453bbdb6d25f66b090bf73b064a7b317b007dd2285c97732fb59aab16b475e7cccf5bc05edc2c3f5a52e2ffee4ab3043aaccc9aa2eddbd69daca7e7f77563e2f679f0e90f330203010001";
  static final String RSA2048_PRIV = "308204be020100300d06092a864886f70d0101010500048204a8308204a40201000282010100c523fe405010a1596656080bc5c1ac07fcc490e9f50d5fc5600c80ec39b06f3d3b3d33ab7e6eb252b7280758cb7a113593d229ca23faf73bd600dee7a743c2ba4c64afe22f6e22fc87d077e84b424efad8d6dc4eb085c3f68f8843f17f34aa0498e9cf765682eaa703328be33c1c15c3369c02b30505c65f149454f83d8a84cb8e53edd0fa24c3c852cb7e43238bfd94085219f00d3a6441594b44ca63f73c7fb61542252f0c30ca55a7db1cf3f57ea183d83ea0cec2f70eb86ff875b63fe148b88d4853189b5c27b702db9eac80812e01bdfed9607647d09b6b7d68b564102e007a8b48f6783ae80293ae2e4b9a1bf7e4a5117f69d8fa19cea2c4e6123c6d990203010001028201000eb6ca85cb540a6eed43f392c95e54b43de9fff4ee5ce2ae8d2631c32fe51ad063a9043fc30e8911c268e2ef7e346caf668a93a2ea3f938f6c40216301e97d51c15cec81c1cf831dfd1712b40c55f52624e4188a69037ae65ebd29710f7103559782300161a0a0d9f9539efc4562c53f0e46e3aeafebc7ec15d1a26beacff96c44722fd4a83b8b58a3a829f954977af4f7b04a2dcf152c31911876f7a3bf576ca13c60d8b3212fce98c83e5df08c26fa13f853d8df7a49907c347c1842597fe64b8897dbfe77637fa6a316d4c577d7319baa71aa256ca354fad349ccc31d6da1703158a4e7dbd8e4f05d4e7ec9a15a70dca2074c5f31e346acb1f108f4b77cbf02818100e99ca274f68d29ccd76cfcb58bfac6b790c0ea6f3c99e7dfdbfca35fe1636b94a66096724be73ed8be21d447f219b991041a158554e6aaa74919b38a77726b0b7ba79cc7087fbdf0257531eaddb329c6c4a4558959532d4923e8834d65ffb5fe68e1171d6d8b5e631b3cd411c1eda1c41788b205c147988b681a17b2dbd8702302818100d808955815e62decfc195d20b448847a4dca2fa0fcd9fd02681558887cb780023cd847e3faba3c670dfe6415ac276b74261f7651717a7b1970cdd07c4539f0d1f4068ae2953ad68dea540b00701194243aecf30c829bb955ec422dc91860923e91c6789448da665b3b1da80c26701abb15c8dffd9f8d7519b1865c9bc417a913028180053f3f66e122ca8d8f492363f080f175ae0aa73958631c922a9ec20ca543566740556b0ba628cb8092c4afbfedf025fadbdcba1f048929cc18183bb0207eb168d09e33274549993a8b9cd642303895f7a0f30ff8c5c8d87b8c12ece0102a6e2c08af0595e39ffdbebc1de1a5847591ec959abc64e4b276faaa9beb6c5903c381028181009a4f273dd006a66f4c73618de6b895c836a060fd011f4415dffabf4e5ea7440c5521b7d82453baa971d96febfb17fd2cedbe336961413784a88a9a8ce975c58a725fe9fc86d38c45ba4765c45e487024a0e277894c11a784b4496122ef02abf37d74e2d42865b80f1a5ec896452e7629841a03c4c99ee532011814363f0f1779028181008d4b64ee13a1e6d624d5418d0f63a51c5febf475580c35953ca64c48208a18a9081beca7ae4d397142c3f1ea5d2dd2402f30a356a393c782bca6325588f45aa1426e96aedbfb22f4a50d9119855dec51193e8ac951f83b469373d4f2769c35389edd5e9804d7e1e64fcbc4c9ef5dfb8fcedf44a9ba5ef7dbf044b6ef6b691312";
  static final String RSA2048_PUB = "30820122300d06092a864886f70d01010105000382010f003082010a0282010100c523fe405010a1596656080bc5c1ac07fcc490e9f50d5fc5600c80ec39b06f3d3b3d33ab7e6eb252b7280758cb7a113593d229ca23faf73bd600dee7a743c2ba4c64afe22f6e22fc87d077e84b424efad8d6dc4eb085c3f68f8843f17f34aa0498e9cf765682eaa703328be33c1c15c3369c02b30505c65f149454f83d8a84cb8e53edd0fa24c3c852cb7e43238bfd94085219f00d3a6441594b44ca63f73c7fb61542252f0c30ca55a7db1cf3f57ea183d83ea0cec2f70eb86ff875b63fe148b88d4853189b5c27b702db9eac80812e01bdfed9607647d09b6b7d68b564102e007a8b48f6783ae80293ae2e4b9a1bf7e4a5117f69d8fa19cea2c4e6123c6d990203010001";
  static final String RSA4096_PRIV = "30820942020100300d06092a864886f70d01010105000482092c308209280201000282020100a54200f9803f1088b8f67b97672f5ad9ab28d1a0a146f091e278e2c005dbf0f3ff4652d5e3ac02a256a051d9d47dd30f24a015ae56811bd04c6dc64ccd33f7f3c30c3294190de13c22f0af26921c418f172936321c661434132f403d3e568fbf7b9bcb78cd6609950ecf57a5aa977308e396f734fff4da7d396617a3286c7c0c515a03d3039faab1a2b531e93e5a27c39ae4c2f3c7a51848daa8c52f292c53ebec730df0c2641ce03c807f1452510d21b8cb4386879c8a062cd887d169d3e749c69339a78c71132022475bfeaee9914fddb0a9bb4e24418bdf8a23d46180f84e9461e8cbdc7d60cd607ea33ef089c327f83027b876cd18f2c3c90b56272670aafa6b1d6c990501293d5dce44fe6676dd76e2df63e28cfb144d4206f75331ec52fc857800d155ac23e465f5266880800599be855e1441b1560cb4b2542dfc6937b3fecf5aed3a901570c76b13c427b6d227bc8305e87165f93400cacfdd2a5a4a9b070db1e272b44aae77d8b142a0d42223f9277691062fa274cc21af6f2bae111f0a12f02284b4956fb03909828019b62bed2810b741ce92980b40fce5b773392e97990aaedc290a589ba109e501b0600d10d0268a1185e2b8da62fc45638f4cd03e6f5e3ecf8e54d306ca42c8eb19c2679242bd5e86bf76a91ae041e78dbc7c661892e6971bbd83890f257c7832d0b18416fe3534417356af6e3a5198292cef0203010001028202002708c82226e0be8f0ce16b9fff8777f6222faa143f03fa9efad782f7c86a83279f0c8554704a98f4af717ee3ed052b6d50415fdda62128e8b2a4db4a18ce45ab164f33433807c743e51ce4c23f90dd0b67751c900995330079e7974ce004a23fa07ad43cdc87558c17cb71f077b2fe4103410d733f621e99a58d2fd8221c3dd0cb067010cfb24f27563f6662a98fb204c9f96ef3161d30f7446ec8e4b2dcfd95a46c28c6cda3c80e4f3c2ac82a096b08a4159f058fd2b1e7738051d46d22d866dcb8b9cd91a6c3d5bb430fbfc0a0fae9da7b781bfe01225a5f9ac98bc8dc25caa9d1d6a31099acdbd60713983248d80800df9f023b4d86af10ffd3e5ada9aec2d2699f239d15a2581bc2881a78e5b35394ad122df16fd6aa8dd95e5c63b1aeb9353bf177c8d5ec9f8321043cf14a8937bdd18a8b751b0e1827470078284ea7aec1a7c7e292c1c63d0fc168013d336ed0bc69cbbd27962a741e3c004f288060d3e06eccd4895f3642b76c7ecc704691271040ed9a3348ab9e99ed69d8f05246949f23df1a6068abd0ad997ad8a19b49e2b9e06b201fc119bb9e55c9700e7e2c3b36e33063f8b6fb6dfd46eac39edc623eea9b191a15fc9f945c382ae551dd589414b2f6cd1dd1bff85455e72fc8de3095726770b205151e4cd006439c28850da2d7ed9bfdfb5b238d33a26188a6aba05babbb252280b33fb7ade49dca5b971fc10282010100e38e15fa6866421bb6f0896307f31ee91234f0909aa3ed68f3517da2e97dd1b492bef9fa35ec8e13fe2705362e6ac8c70aaa06753ceba9d22228a77263ac55f8ff095af22e216d3d8711053bbd9c04fd46fe0e874f0fe7bc2df4d23ed27e0217a4a7f4b6a36c3f8392174b5889b0e8851d9d5adaf0797d8b55cf03ffaff8e13a711320c0d3a3f4988dd91922971b90a0d2d9157ff703995bc18244d75981efed0a71244ca3258ee4668945b641bde0e82f0313f92e0d248e0ae497c3ca88fa891633e048aa6d33792897e0b4b2c7013da3d2f5555430b47a5956c4ccd604dd928096e2e35643500317465a2e462328676bd45ade414df2a77b26ebab9145d0850282010100b9ea5d9e70c3ccb78fc6c5a8ecca31d4c60a8fc8c4f86601893cefa26f8e7da9db99aa051d1a2d2fc9a90d57b9e51ecc22b4928a1ecd716f304871080316ca20417c3e2099740273005c701e96691916b5b465d39ce5e43425edd4a93d3829d2e4559e0510ec4452fd6e9af53f919128d7a82bf1bd57ed1ba8e9356539eb605efc6904789c390e6b543e717efd95d3561cd47c6570f9a6e9f8834cc0bc8718c5f00cef222daa5cadce4506e0a4749c58907e20e76350a0064b9627df3b2c6f2af72df516084c2a45099603c9e293dd73e9c4cec57b11da447151bd7c03180cb0ea64e9e68e170609a71ba91f39cbcdbdebf5a01230601d25850aeae9583a5be30282010100ce6c673d9815236536c7ef2979ddaf2da909832cfa4b38a39b0e52954590907a69207b6de21aec2bf0c2fef44e9929f77d920d77aec2ed73a4ef122f2f81f71f8063c12fae6f3e44b150dc597c409b3a137b863c72993013c1f0b404af3805b7e2f34587a4aa1ed7c0e006c693697b14be6faf2aab38da8d5a5308029b647f145fdd053a470315708a44e58b3e5e900d8417cf6c1ced13e26ba13bc7caf7976985ae6b4a66393cedaea25a2de267582de7efb7dfb449d1de54bd577b1230be6d3b49e5eca545988b112aed799e2feecd36deb91525e164e714422516d812e3d8f1736ef0e1a100653d68e187d6b23005d98872c1e9a5c738ecfbba9011a1ae6d028201006b5a6492bfc4a02a82b021a4c88e7cb5c36187e343b1b79d3d74dd5eeb91d9084310f93718b5ebcfc35f859fd96cef1aab139fe677a0e3d67387f114d24bcf8d4ea30270ea8b2d7ae083800e7985d881df8c7a9bf5e65d9eab2428ff4ca568a929463307f3dcaa1b4dd2175274518703917bbf5c489c44030bc716190c97d8bf207b37a4b978ccd5b70093a2e3a527327b554b3b7c3ffc5cf02e491ca6005092c369849034d441cdeee4b6f2f2a38f4028b75c22a09b86bbfbdb89cc822bc749850f998d0e5f84acf6bb1416f869af9f662649cb88a427680c134a1a18e34338c9305a4bd252831f01ca9c1eb6cdf350aeb6d7a6891e86d60a7be267b9958147028201000cf4e561fdb87170292238251e17b0d1d54b1a8f2cba29056d98e119aacac56786cb743e1b27ea417df9f9f7d13b66dc2451af4394afee30ce2f44f1001b30175bc3c4066b35779bb6d28d4b158317e519e5d3161dbc38f74084810e2c24b7f2fb4714d9f34e8c2ff4a0dddbf2a14c2b842e9b2eb0432c7c3ed524b40b63bb79cb2651c7d34423a8c7955bc23d1a27f65b25b9c59d90bad7f8d54bb83eee7a3d49fdd75758a6c70ec39dc3684e7bd8a2358f6ff9508a84f391594317624b8f9117ee2aaa38aa41217bcf2320609a907429786d50101e65d63ce273b8c815af864edeb789059215d97b109f596235924c897cff5059bfd0a6535a5ced2ce24432";
  static final String RSA4096_PUB = "30820222300d06092a864886f70d01010105000382020f003082020a0282020100a54200f9803f1088b8f67b97672f5ad9ab28d1a0a146f091e278e2c005dbf0f3ff4652d5e3ac02a256a051d9d47dd30f24a015ae56811bd04c6dc64ccd33f7f3c30c3294190de13c22f0af26921c418f172936321c661434132f403d3e568fbf7b9bcb78cd6609950ecf57a5aa977308e396f734fff4da7d396617a3286c7c0c515a03d3039faab1a2b531e93e5a27c39ae4c2f3c7a51848daa8c52f292c53ebec730df0c2641ce03c807f1452510d21b8cb4386879c8a062cd887d169d3e749c69339a78c71132022475bfeaee9914fddb0a9bb4e24418bdf8a23d46180f84e9461e8cbdc7d60cd607ea33ef089c327f83027b876cd18f2c3c90b56272670aafa6b1d6c990501293d5dce44fe6676dd76e2df63e28cfb144d4206f75331ec52fc857800d155ac23e465f5266880800599be855e1441b1560cb4b2542dfc6937b3fecf5aed3a901570c76b13c427b6d227bc8305e87165f93400cacfdd2a5a4a9b070db1e272b44aae77d8b142a0d42223f9277691062fa274cc21af6f2bae111f0a12f02284b4956fb03909828019b62bed2810b741ce92980b40fce5b773392e97990aaedc290a589ba109e501b0600d10d0268a1185e2b8da62fc45638f4cd03e6f5e3ecf8e54d306ca42c8eb19c2679242bd5e86bf76a91ae041e78dbc7c661892e6971bbd83890f257c7832d0b18416fe3534417356af6e3a5198292cef0203010001";

  static String hex(byte[] b) {
    StringBuilder s = new StringBuilder();
    for (byte x : b) s.append(String.format("%02x", x));
    return s.toString();
  }

  static byte[] unhex(String s) {
    byte[] out = new byte[s.length() / 2];
    for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return out;
  }

  static KeyPair x25519KeyPair(String scalarHex, String derHex) throws Exception {
    KeyFactory kf = KeyFactory.getInstance("XDH");
    PrivateKey priv = kf.generatePrivate(new XECPrivateKeySpec(NamedParameterSpec.X25519, unhex(scalarHex)));
    PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(unhex(derHex)));
    if (!hex(((XECPrivateKey) priv).getScalar().get()).equals(scalarHex)) throw new IllegalStateException("scalar round trip");
    return new KeyPair(pub, priv);
  }

  static void emitSession(String id, KeyPair serverKey, KeyPair clientKey, int protocol, long salt,
      boolean auth, String clientName) throws Exception {
    SessionCommonInfo info = new SessionCommonInfo(protocol, salt, auth);
    SessionKeyExchange server = new SessionKeyExchange(info, SessionKeyExchange.DEFAULT_SERVER_SIDE, "server", serverKey);
    SessionKeyExchange client = new SessionKeyExchange(info, SessionKeyExchange.DEFAULT_CLIENT_SIDE, clientName, clientKey);
    SessionKeys sk = server.createSessionKeys(new PublicPeerInfo(clientKey.getPublic(), clientName));
    SessionKeys ck = client.createSessionKeys(new PublicPeerInfo(serverKey.getPublic(), "server"));
    byte[] integ = sk.computeIntegrityDigest();
    if (!Arrays.equals(integ, ck.computeIntegrityDigest())
        || !Arrays.equals(sk.streamAToB().getEncoded(), ck.streamAToB().getEncoded())
        || !Arrays.equals(sk.streamBToA().getEncoded(), ck.streamBToA().getEncoded())
        || !sk.computeKeysAuthenticationDigest().equals(ck.computeKeysAuthenticationDigest())) {
      throw new IllegalStateException("client/server session keys differ");
    }
    StreamCryptoUtils.IVPair ivs = new StreamCryptoUtils.IVGenerator(integ).generatePair();
    System.out.println("session." + id + ".protocol=" + protocol);
    System.out.println("session." + id + ".salt=" + salt);
    System.out.println("session." + id + ".auth=" + (auth ? 1 : 0));
    System.out.println("session." + id + ".server_name=server");
    System.out.println("session." + id + ".client_name=" + clientName);
    System.out.println("session." + id + ".server_der=" + hex(serverKey.getPublic().getEncoded()));
    System.out.println("session." + id + ".client_der=" + hex(clientKey.getPublic().getEncoded()));
    System.out.println("session." + id + ".a_to_b=" + hex(sk.streamAToB().getEncoded()));
    System.out.println("session." + id + ".b_to_a=" + hex(sk.streamBToA().getEncoded()));
    System.out.println("session." + id + ".auth_signature=" + hex(sk.authSignature().getEncoded()));
    System.out.println("session." + id + ".integrity_signature=" + hex(sk.integritySignature().getEncoded()));
    System.out.println("session." + id + ".integrity_digest=" + hex(integ));
    System.out.println("session." + id + ".auth_digest=" + sk.computeKeysAuthenticationDigest());
    System.out.println("session." + id + ".iv_s2c=" + hex(ivs.serverToClient().getIV()));
    System.out.println("session." + id + ".iv_c2s=" + hex(ivs.clientToServer().getIV()));
  }

  static void emitIvs(String id, byte[] seed) {
    StreamCryptoUtils.IVPair ivs = new StreamCryptoUtils.IVGenerator(seed).generatePair();
    System.out.println("iv." + id + ".seed=" + hex(seed));
    System.out.println("iv." + id + ".hash=" + Arrays.hashCode(seed));
    System.out.println("iv." + id + ".s2c=" + hex(ivs.serverToClient().getIV()));
    System.out.println("iv." + id + ".c2s=" + hex(ivs.clientToServer().getIV()));
  }

  static final class FixedRandom extends SecureRandom {
    private final long seed;
    private final byte[] bytes;

    FixedRandom(long seed, byte[] bytes) {
      this.seed = seed;
      this.bytes = bytes;
    }

    @Override public long nextLong() {
      return seed;
    }

    @Override public void nextBytes(byte[] out) {
      for (int i = 0; i < out.length; i++) out[i] = bytes[i % bytes.length];
    }
  }

  static final class FixedChannelId implements ChannelId {
    @Override public String asLongText() { return "fixed-channel"; }
    @Override public String asShortText() { return "fixed"; }
    @Override public int compareTo(ChannelId other) { return 0; }
    @Override public int hashCode() { return 0x13572468; }
  }

  static void emitFactory() throws Exception {
    long seed = 0x1122334455667788L;
    byte[] scalar = unhex(S1_SCALAR);
    KeyPairGenerator g = KeyPairGenerator.getInstance("XDH");
    g.initialize(NamedParameterSpec.X25519, new FixedRandom(seed, scalar));
    KeyPair kp = g.generateKeyPair();
    System.out.println("factory.seed=" + seed);
    System.out.println("factory.channel_hash=" + 0x13572468);
    System.out.println("factory.key_scalar=" + hex(((XECPrivateKey) kp.getPrivate()).getScalar().get()));
    System.out.println("factory.key_der=" + hex(kp.getPublic().getEncoded()));

    SessionKeyExchange.ServerSideFactory f = new SessionKeyExchange.ServerSideFactory(new FixedRandom(seed, scalar), 60000L);
    SessionKeyExchange ex1 = f.createServerSide(new FixedChannelId(), "server", 779, true);
    SessionKeyExchange ex2 = f.createServerSide(new FixedChannelId(), "server", 779, true);
    System.out.println("factory.salt1=" + ex1.commonInfo().salt());
    System.out.println("factory.salt2=" + ex2.commonInfo().salt());
    System.out.println("factory.pub1=" + hex(ex1.publicKey().getEncoded()));
    System.out.println("factory.pub2=" + hex(ex2.publicKey().getEncoded()));

    SessionKeyExchange.ServerSideFactory f0 = new SessionKeyExchange.ServerSideFactory(new FixedRandom(seed, scalar), 0L);
    SessionKeyExchange r1 = f0.createServerSide(new FixedChannelId(), "server", 779, true);
    SessionKeyExchange r2 = f0.createServerSide(new FixedChannelId(), "server", 779, true);
    System.out.println("factory.rekey_salt1=" + r1.commonInfo().salt());
    System.out.println("factory.rekey_salt2=" + r2.commonInfo().salt());
    System.out.println("factory.rekey_pub=" + hex(r2.publicKey().getEncoded()));
  }

  static String pem(String pkcs8Hex) {
    String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(unhex(pkcs8Hex));
    return "-----BEGIN RSA PRIVATE KEY-----\n" + body + "\n-----END RSA PRIVATE KEY-----\n";
  }

  static void emitRsa() throws Exception {
    byte[] msg = "minecraft signed payload fixture".getBytes(StandardCharsets.UTF_8);
    System.out.println("rsa.message=" + hex(msg));
    String[] bitsList = {"1024", "2048", "4096"};
    String[] privList = {RSA1024_PRIV, RSA2048_PRIV, RSA4096_PRIV};
    String[] pubList = {RSA1024_PUB, RSA2048_PUB, RSA4096_PUB};
    for (int i = 0; i < bitsList.length; i++) {
      String bits = bitsList[i];
      PrivateKey priv = SigningCryptoUtils.stringToPemRsaPrivateKey(pem(privList[i]));
      PublicKey pub = SigningCryptoUtils.byteToPublicKey(unhex(pubList[i]));
      if (!Arrays.equals(pub.getEncoded(), unhex(pubList[i]))) throw new IllegalStateException("rsa der round trip");
      byte[] sig256 = Signer.from(priv, SigningCryptoUtils.SIGNING_ALGORITHM).sign(msg);
      Signature sha1 = Signature.getInstance("SHA1withRSA");
      sha1.initSign(priv);
      sha1.update(msg);
      byte[] sig1 = sha1.sign();
      if (!SignatureValidator.from(pub, SigningCryptoUtils.SIGNING_ALGORITHM).validate(msg, sig256)
          || !SignatureValidator.from(pub, "SHA1withRSA").validate(msg, sig1)) {
        throw new IllegalStateException("vanilla signature verify failed");
      }
      System.out.println("rsa." + bits + ".public_der=" + hex(pub.getEncoded()));
      System.out.println("rsa." + bits + ".sig_sha256=" + hex(sig256));
      System.out.println("rsa." + bits + ".sig_sha1=" + hex(sig1));
    }

    UUID profileId = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    long expires = 1700000000000L;
    byte[] playerDer = unhex(RSA2048_PUB);
    ByteBuffer payload = ByteBuffer.allocate(24 + playerDer.length).order(ByteOrder.BIG_ENDIAN);
    payload.putLong(profileId.getMostSignificantBits());
    payload.putLong(profileId.getLeastSignificantBits());
    payload.putLong(expires);
    payload.put(playerDer);
    byte[] payloadBytes = payload.array();
    PrivateKey servicesPriv = SigningCryptoUtils.stringToPemRsaPrivateKey(pem(RSA4096_PRIV));
    byte[] profileSig = Signer.from(servicesPriv, "SHA1withRSA").sign(payloadBytes);
    PublicKey servicesPub = SigningCryptoUtils.byteToPublicKey(unhex(RSA4096_PUB));
    if (!SignatureValidator.from(servicesPub, "SHA1withRSA").validate(payloadBytes, profileSig)) {
      throw new IllegalStateException("profile signature verify failed");
    }
    System.out.println("profile.services_key_der=" + RSA4096_PUB);
    System.out.println("profile.player_key_der=" + RSA2048_PUB);
    System.out.println("profile.uuid=069a79f4-44e9-4726-a5be-fca90e38aaf5");
    System.out.println("profile.expires_ms=" + expires);
    System.out.println("profile.payload=" + hex(payloadBytes));
    System.out.println("profile.signature=" + hex(profileSig));
  }

  public static void main(String[] args) throws Exception {
    System.out.println("x25519.s1.scalar=" + S1_SCALAR);
    System.out.println("x25519.s1.der=" + S1_DER);
    System.out.println("x25519.c1.scalar=" + C1_SCALAR);
    System.out.println("x25519.c1.der=" + C1_DER);
    System.out.println("x25519.s2.scalar=" + S2_SCALAR);
    System.out.println("x25519.s2.der=" + S2_DER);

    KeyPair s1 = x25519KeyPair(S1_SCALAR, S1_DER);
    KeyPair c1 = x25519KeyPair(C1_SCALAR, C1_DER);
    KeyPair s2 = x25519KeyPair(S2_SCALAR, S2_DER);
    emitSession("case1", s1, c1, 779, 0x0123456789abcdefL, true, "Steve");
    emitSession("case2", s2, c1, 778, -0x0123456789abcdefL, false, "Alex_123");
    emitSession("case3", s1, c1, 0, 0L, false, "Zażółć");

    byte[] seed1 = new byte[32];
    for (int i = 0; i < 32; i++) seed1[i] = (byte) i;
    byte[] seed2 = new byte[32];
    Arrays.fill(seed2, (byte) 0xff);
    byte[] seed3 = new byte[32];
    for (int i = 0; i < 32; i++) seed3[i] = (byte) (0x80 + i);
    emitIvs("seed1", seed1);
    emitIvs("seed2", seed2);
    emitIvs("seed3", seed3);

    emitFactory();
    emitRsa();
  }
}
