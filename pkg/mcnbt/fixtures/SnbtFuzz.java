import java.io.BufferedWriter; import java.nio.file.*; import java.util.*;
import net.minecraft.nbt.*; import com.mojang.brigadier.*; import com.mojang.brigadier.exceptions.*;
import net.minecraft.network.chat.*; import net.minecraft.network.chat.contents.*;
/** Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" SnbtFuzz.java OUT.tsv 60000 SEED
 * Writes random SNBT and vanilla's answer to each: `input \t mode \t ok|err \t snbt-or-key \t args \t cursor \t message`. */
public class SnbtFuzz {
  static Random r;
  static String[] ATOMS={"{","}","[","]","(",")",",",":",";","\"","'","\\"," ","  ","\t","\n","a","b","B","I","L","s","S","u","U","x","0x","0b","0","1","00","7","_","-","+",".","e","E","f","F","d","D","i","l","true","FALSE","bool(","uuid(","nope(","1b","2s","128b","-129b","300ub","70000us","99999999999","-99999999999","0xffffffffff","0xFFFFFFFFFFFFFFFFFFL","18446744073709551615uL","18446744073709551616ul","99999999999999999999999ul","4294967296ui","99999999999999999999ui","0b1111111111b","-0x1","1e39f","1e400","1.5","1e99999999999","1e-99999999999",".5","5.","[I;","[B;","[L;","\\n","\\x4","\\x41","\\u12","\\u00e9","\\ud83d","\\ude00","\\U0001F600","\\U7fffffff","\\UFFFFFFFF","\\N{SNOWMAN}","\\N{NOPE}","\\N{","\\q","é","😀","\ud83d","\ude00","\udbfe\udc3d","\\udbfe","\\udc3d","\\U0010F83D","\u00a0","\u2003","key","minecraft:stone","1_000","_1","1_","''","\"\"","{a:1}","[1,2]","f81d4fae-7dec-11d0-a765-00a0c91e6bf6","'1-2-3-4-5'","#","/"};
  static String[] SEEDS={"{b:1b,s:2s,i:3,l:4L,f:5.5f,d:6.25d}","[B;1b,2,-3b]","[I;1,0xFF,3ub]","[L; 1L, 2i, 0x7FFFFFFFFFFFFFFF]","{a:\"tab\\t\\x41\\N{SNOWMAN}\",b:'it\"s'}","[bool(1),uuid('f81d4fae-7dec-11d0-a765-00a0c91e6bf6')]","{a:{b:[1,2,{c:\"é😀\"}]}, 'x y':TRUE,}","{Owner:[I;-1,2,3,4],Tags:[\"a\"],Pos:[1.0d,2e3,-.5f]}","0x_FF","1_0.5_0e+1_0f","+5sB","-3 u i"};
  static String gen(){ StringBuilder b=new StringBuilder(); if(r.nextInt(3)==0){int n=1+r.nextInt(7);for(int i=0;i<n;i++)b.append(ATOMS[r.nextInt(ATOMS.length)]);return b.toString();}
    b.append(SEEDS[r.nextInt(SEEDS.length)]); int m=r.nextInt(4); for(int i=0;i<m&&b.length()>0;i++){int at=r.nextInt(b.length()+1);switch(r.nextInt(4)){case 0->b.setLength(at);case 1->{if(at<b.length()&&!Character.isSurrogate(b.charAt(at)))b.deleteCharAt(at);}case 2->{if(at==0||!Character.isHighSurrogate(b.charAt(at-1)))b.insert(at,ATOMS[r.nextInt(ATOMS.length)]);}default->{if(at<b.length()&&!Character.isSurrogate(b.charAt(at)))b.replace(at,at+1,ATOMS[r.nextInt(ATOMS.length)]);}}} return b.toString(); }
  /** Half a surrogate pair is written `\\uXXXX`. */
  static String esc(String s){StringBuilder o=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);
     if(Character.isHighSurrogate(c)&&i+1<s.length()&&Character.isLowSurrogate(s.charAt(i+1))){o.append(c).append(s.charAt(++i));continue;}
     if(Character.isSurrogate(c)){o.append(String.format("\\u%04x",(int)c));continue;} switch(c){case '\\'->o.append("\\\\");case '\t'->o.append("\\t");case '\n'->o.append("\\n");case '\r'->o.append("\\r");default->o.append(c);}}return o.toString();}
  public static void main(String[] a)throws Exception{ net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
    TagParser<Tag> any=TagParser.create(NbtOps.INSTANCE); int n=Integer.parseInt(a[1]); r=new Random(Long.parseLong(a[2]));
    try(BufferedWriter w=Files.newBufferedWriter(Path.of(a[0]))){ for(int k=0;k<n;){ String s=gen(); boolean full=r.nextBoolean(); String line;
      StringReader rd=new StringReader(s);
      try{ Tag t= full?any.parseFully(s):any.parseAsArgument(rd); line="ok\t"+esc(t.toString())+"\t\t"+(full?0:rd.getCursor())+"\t"; }
      catch(CommandSyntaxException e){ Component c=ComponentUtils.fromMessage(e.getRawMessage()); TranslatableContents tc=(TranslatableContents)c.getContents(); StringBuilder ar=new StringBuilder(); for(Object o:tc.getArgs())ar.append(o); line="err\t"+tc.getKey()+"\t"+esc(ar.toString())+"\t"+e.getCursor()+"\t"+esc(e.getMessage()); }
      k++; w.write(esc(s)+"\t"+(full?"full":"arg")+"\t"+line+"\n"); } } }
}
