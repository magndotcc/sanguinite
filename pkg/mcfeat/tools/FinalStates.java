import com.google.gson.*; import java.io.*; import java.util.*;
import net.minecraft.SharedConstants; import net.minecraft.server.Bootstrap; import net.minecraft.core.*; import net.minecraft.core.registries.*;
import net.minecraft.world.level.block.*; import net.minecraft.world.level.block.state.*; import net.minecraft.commands.arguments.blocks.BlockStateParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
// Records what vanilla's BlockStateParser makes of a jigsaw's final_state, for pkg/mcfeat/final_states.blood: right ones, wrong ones and
// ones changed at random. No server is started.
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" FinalStates.java OUT CASES
// A line of OUT: {"text", "state": its number} or {"text", "why": the exception's message}.
public class FinalStates {
  static Random r=new Random(20261228); static String pick(String... s){return s[r.nextInt(s.length)];}
  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    HolderGetter<Block> blocks=BuiltInRegistries.BLOCK; PrintStream o=new PrintStream(a[0],"UTF-8"); List<Block> all=new ArrayList<>(); BuiltInRegistries.BLOCK.forEach(all::add);
    Set<String> seen=new HashSet<>(); int n=Integer.parseInt(a[1]);
    for(String s:new String[]{"","minecraft:air","minecraft:structure_void","stone","#stone","minecraft:","a:b:c","Stone","oak_stairs[","oak_stairs[]","oak_stairs[ ]","oak_stairs[facing=east","oak_stairs[facing=east,]","oak_stairs[,facing=east]","chest{}","chest{","chest{a:1","chest[facing=east]{Items:[]}x","chest {","stone{a:'\u00e9\ud83d\ude00'","oak_stairs[facing='\u00e9\ud83d\ude00\u00e9\u00e9\u00e9\u00e9\u00e9']","oak_stairs[facing=\"ea\\st\"]","oak_stairs['facing'=\"east\"]","oak_stairs[facing=\"east]","repeater[delay=+2]","repeater[delay=02]","repeater[delay=-2]","composter[level=-0]","repeater[delay=\"\"]","repeater[delay=99999999999]","stone[a=b]","oak_stairs[facing=east]]","oak_stairs[facing==east]","oak_stairs[facing=east half=top]"}) one(o,blocks,s,seen);
    while(seen.size()<n){
      BlockState st=pickState(all); String s=BlockStateParser.serialize(st); if(r.nextInt(3)==0) s=s.replace("minecraft:","");
      int k=r.nextInt(8);
      if(k==1) s=s.replace(",",pick(" , ",", ",",,",";")); if(k==2) s=s.replace("=",pick(" = ","= ","","==",":")); if(k==3) s+=pick("{}","{a:1b}","{a:[1,2}","{a:}"," {}","x","[]","{\"a\":\"b\\\"\"}");
      if(k==4&&s.contains("[")) s=s.replace("[",pick("[lit=true,","[facing=north,","[waterlogged=maybe,","[level=03,","[\"axis\"='y',","[age=+1,","[no_such=1,"));
      if(k>=5) for(int i=r.nextInt(3);i>=0&&s.length()>1;i--){ int at=r.nextInt(s.length()); String c=pick("","a","[","]","=",",","\"","'","\\"," ","{","#","1","\u00e9","\ud83d\ude00","-","A"); s=s.substring(0,at)+c+s.substring(r.nextBoolean()?at+1:at); if(!valid(s)) s="stone"; }
      one(o,blocks,s,seen); }
    o.close(); }
  static boolean valid(String s){ for(int i=0;i<s.length();i++){ char c=s.charAt(i); if(Character.isHighSurrogate(c)){ if(i+1>=s.length()||!Character.isLowSurrogate(s.charAt(++i))) return false; } else if(Character.isLowSurrogate(c)) return false; } return true; }
  static BlockState pickState(List<Block> all){ while(true){ Block b=all.get(r.nextInt(all.size())); List<BlockState> l=b.getStateDefinition().getPossibleStates(); if(l.size()==1&&r.nextInt(6)!=0) continue; return l.get(r.nextInt(l.size())); } }
  static void one(PrintStream o,HolderGetter<Block> blocks,String s,Set<String> seen){ if(!seen.add(s)) return; JsonObject j=new JsonObject(); j.addProperty("text",s);
    try { j.addProperty("state",Block.getId(BlockStateParser.parseForBlock(blocks,s,true).blockState())); } catch(CommandSyntaxException e){ j.addProperty("why",e.getMessage()); } o.println(j); }
}
