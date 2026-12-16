import dz.orsec.core.*;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import dz.orsec.platform.cache.SqliteCache;
import java.nio.file.*;
import java.util.*;

/** Checks the extracted persistence boundary and existing public entry points. */
public class InfrastructureCompatibilityTest {
 public static void main(String[] args) throws Exception {
  Path dir=Files.createTempDirectory("orsec-cache-boundary-");
  Path file=dir.resolve("cache.sqlite");
  State fallback=new State();fallback.revision=3;
  List<Operation> loaded=new ArrayList<>();
  if(SqliteCache.load(file,fallback,loaded)!=fallback)throw new AssertionError("empty cache fallback");
  State state=new State();state.revision=19;
  Record record=Record.of("BOUNDARY-1","REPORT","Évacuation العربية","PC07","NOUVEAU","","",0,0);
  state.records.put(record.id,record);state.log("PC07","CREATE",record.id);
  Operation first=Operation.create(Role.PC07,record),second=Operation.edit(Role.PC07,record,1);
  SqliteCache.save(file,state,List.of(first,second));
  State restored=SqliteCache.load(file,new State(),loaded);
  if(!Arrays.equals(Codec.state(state),Codec.state(restored)))throw new AssertionError("snapshot bytes changed");
  if(!loaded.stream().map(o->o.opId).toList().equals(List.of(first.opId,second.opId)))throw new AssertionError("queue order changed");
  // A failed transaction must preserve the prior snapshot and queue, including order.
  State replacement=new State();replacement.revision=99;
  try {SqliteCache.save(file,replacement,List.of(first,first));throw new AssertionError("duplicate queue IDs accepted");}
  catch(java.sql.SQLException expected) { }
  loaded.clear();restored=SqliteCache.load(file,new State(),loaded);
  if(restored.revision!=19||loaded.size()!=2)throw new AssertionError("failed save was not rolled back");
  SqliteCache.save(file,state,List.of());loaded.clear();SqliteCache.load(file,new State(),loaded);
  if(!loaded.isEmpty())throw new AssertionError("queue not cleared");
  System.setProperty("user.home",dir.toString());
  System.clearProperty("orsec.demo");System.clearProperty("orsec.dataset");
  if(!AppPaths.data().equals(dir.resolve(".orsec-sprint3-v31")))throw new AssertionError("normal profile changed");
  System.setProperty("orsec.dataset","true");
  if(!AppPaths.data().equals(dir.resolve(".orsec-tichy-presentation-v7")))throw new AssertionError("presentation profile changed");
  System.setProperty("orsec.demo","true");
  if(!AppPaths.fire()||!AppPaths.data().equals(dir.resolve(".orsec-fire-demo-v35")))throw new AssertionError("demo precedence changed");
  Discovery.Found found=new Discovery.Found("127.0.0.1",4178,"PC07");
  if(!found.toString().equals("PC07 · 127.0.0.1:4178"))throw new AssertionError("discovery public value changed");
  if(OrsecAiClient.class.getMethod("ask",String.class).getReturnType()!=java.util.concurrent.CompletableFuture.class)throw new AssertionError("RAG facade text API changed");
  for(int i=1;i<=7;i++)Class.forName("dz.orsec.pc0"+i+".Launcher",false,InfrastructureCompatibilityTest.class.getClassLoader());
  System.out.println("PASS: cache bytes, order, rollback, queue clearing, profile precedence, public APIs and 7 launchers");
 }
}
