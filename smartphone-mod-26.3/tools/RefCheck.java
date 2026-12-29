import java.util.*; import java.util.jar.*; import org.objectweb.asm.*;
/** RefCheck mod.jar -- game.jar...: every NeoForge class, method and field the mod uses must exist there. */
public class RefCheck {
  record C(String sup, String[] itf, Set<String> m) {}
  static Map<String,C> game=new HashMap<>(); static Set<String> bad=new TreeSet<>();
  static boolean known(String c){return c.startsWith("net/neoforged/");}
  static boolean has(String c,String k){ if(c==null) return false; C x=game.get(c); if(x==null) return !known(c); if(x.m.contains(k)) return true; if(has(x.sup,k)) return true; for(String i:x.itf) if(has(i,k)) return true; return false; }
  static void cls(String c,String w){ if(c==null) return; while(c.startsWith("[")) c=c.substring(1); if(c.startsWith("L")&&c.endsWith(";")) c=c.substring(1,c.length()-1); if(known(c)&&!game.containsKey(c)) bad.add("class "+c+"   in "+w); }
  public static void main(String[] a) throws Exception {
    for(int i=2;i<a.length;i++) try(JarFile j=new JarFile(a[i])){ for(var e:Collections.list(j.entries())) if(e.getName().endsWith(".class")){ var r=new ClassReader(j.getInputStream(e).readAllBytes()); var m=new HashSet<String>();
      r.accept(new ClassVisitor(Opcodes.ASM9){ public MethodVisitor visitMethod(int x,String n,String d,String s,String[] q){m.add(n+d);return null;} public FieldVisitor visitField(int x,String n,String d,String s,Object v){m.add(n+":"+d);return null;}},7);
      game.putIfAbsent(r.getClassName(),new C(r.getSuperName(),r.getInterfaces(),m)); if(game.get(r.getClassName())!=null) game.get(r.getClassName()).m.addAll(m);} }
    try(JarFile j=new JarFile(a[0])){ for(var e:Collections.list(j.entries())) if(e.getName().endsWith(".class")){ var r=new ClassReader(j.getInputStream(e).readAllBytes()); String w=r.getClassName();
      cls(r.getSuperName(),w); for(String i:r.getInterfaces()) cls(i,w);
      r.accept(new ClassVisitor(Opcodes.ASM9){ public MethodVisitor visitMethod(int x,String n,String d,String s,String[] q){ for(Type t:Type.getArgumentTypes(d)) cls(t.getDescriptor(),w); return new MethodVisitor(Opcodes.ASM9){
        void ref(String o,String k){ if(o.startsWith("[")) return; cls(o,w); if(game.containsKey(o)&&!has(o,k)) bad.add(o+" . "+k+"   in "+w); }
        public void visitMethodInsn(int op,String o,String nn,String dd,boolean it){ref(o,nn+dd);} public void visitFieldInsn(int op,String o,String nn,String dd){ref(o,nn+":"+dd);} public void visitTypeInsn(int op,String t){cls(t,w);}
        public void visitLdcInsn(Object v){ if(v instanceof Type t) cls(t.getDescriptor(),w);}
        public void visitInvokeDynamicInsn(String nn,String dd,Handle h,Object... as){ for(Object o:as) if(o instanceof Handle g) ref(g.getOwner(),g.getName()+(g.getTag()<=4?":":"")+g.getDesc()); } }; } },0); } }
    bad.forEach(System.out::println); System.out.println(a[0].replaceAll(".*/","")+": "+bad.size()+" missing (game classes "+game.size()+")"); }
}
