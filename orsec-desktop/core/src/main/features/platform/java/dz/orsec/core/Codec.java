package dz.orsec.core;

import java.io.*;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;

/** Bounded, explicit binary wire format: no Java object deserialization over the network. */
public final class Codec {
    private Codec(){}
    private static final int MAGIC = 0x4f525333;
    private static void writeStr(DataOutputStream w,String s)throws IOException{byte[] b=(s==null?"":s).getBytes(java.nio.charset.StandardCharsets.UTF_8);if(b.length>65536)throw new IOException("String too long");w.writeInt(b.length);w.write(b);}
    private static String readStr(DataInputStream r)throws IOException{int len=r.readInt();if(len<0||len>65536)throw new IOException("Bad string length");byte[] b=r.readNBytes(len);if(b.length!=len)throw new EOFException();return new String(b,java.nio.charset.StandardCharsets.UTF_8);}
    private static void start(DataOutputStream w)throws IOException{w.writeInt(MAGIC);w.writeInt(3);}
    private static int check(DataInputStream r)throws IOException{if(r.readInt()!=MAGIC)throw new IOException("Unsupported protocol");int v=r.readInt();if(v<1||v>3)throw new IOException("Unsupported protocol");return v;}
    private static void record(DataOutputStream w,Record r)throws IOException{for(String s:new String[]{r.id,r.kind,r.title,r.owner,r.status,r.detail,r.location})writeStr(w,s);w.writeInt(r.number);w.writeInt(r.capacity);w.writeInt(r.version);w.writeLong(r.updated);w.writeInt(r.fields.size());for(var e:r.fields.entrySet()){writeStr(w,e.getKey());writeStr(w,e.getValue());}}
    private static Record record(DataInputStream r,int protocol)throws IOException{Record v=new Record();v.id=readStr(r);v.kind=readStr(r);v.title=readStr(r);v.owner=readStr(r);v.status=readStr(r);v.detail=readStr(r);v.location=readStr(r);v.number=r.readInt();v.capacity=r.readInt();v.version=r.readInt();v.updated=r.readLong();if(protocol>=2){int n=r.readInt();if(n<0||n>100)throw new IOException("Too many fields");for(int i=0;i<n;i++)v.fields.put(readStr(r),readStr(r));}return v;}
    private static void entry(DataOutputStream w,Entry e)throws IOException{w.writeLong(e.index);w.writeLong(e.time);for(String s:new String[]{e.actor,e.verb,e.subject,e.previousHash,e.hash})writeStr(w,s);}
    private static Entry entry(DataInputStream r)throws IOException{Entry v=new Entry();v.index=r.readLong();v.time=r.readLong();v.actor=readStr(r);v.verb=readStr(r);v.subject=readStr(r);v.previousHash=readStr(r);v.hash=readStr(r);return v;}
    public static byte[] state(State s)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream w=new DataOutputStream(b);start(w);w.writeLong(s.revision);w.writeInt(s.records.size());for(Record v:s.records.values())record(w,v);w.writeInt(s.journal.size());for(Entry v:s.journal)entry(w,v);w.writeInt(s.appliedOps.size());for(String op:s.appliedOps)writeStr(w,op);w.flush();return b.toByteArray();}
    public static State state(byte[] b)throws IOException{DataInputStream r=new DataInputStream(new ByteArrayInputStream(b));int protocol=check(r);State s=new State();s.revision=r.readLong();int count=r.readInt();if(count<0||count>50000)throw new IOException("Records out of range");for(int i=0;i<count;i++){Record v=record(r,protocol);s.records.put(v.id,v);}count=r.readInt();if(count<0||count>200000)throw new IOException("Journal too large");for(int i=0;i<count;i++)s.journal.add(entry(r));if(r.available()>0){count=r.readInt();if(count<0||count>1000000)throw new IOException("Operation index too large");for(int i=0;i<count;i++)s.appliedOps.add(readStr(r));}return s;}
    public static byte[] operation(Operation o)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream w=new DataOutputStream(b);start(w);writeStr(w,o.opId);writeStr(w,o.actor);writeStr(w,o.module);writeStr(w,o.mode);writeStr(w,o.subject);w.writeInt(o.baseVersion);w.writeLong(o.time);record(w,o.record);w.flush();return b.toByteArray();}
    public static Operation operation(byte[] b)throws IOException{DataInputStream r=new DataInputStream(new ByteArrayInputStream(b));int protocol=check(r);Operation o=new Operation();o.opId=readStr(r);o.actor=readStr(r);o.module=protocol>=3?readStr(r):"";o.mode=readStr(r);o.subject=readStr(r);o.baseVersion=r.readInt();o.time=r.readLong();o.record=record(r,protocol);return o;}
    public static byte[] result(Result q)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream w=new DataOutputStream(b);start(w);writeStr(w,q.code);writeStr(w,q.detail);w.writeLong(q.revision);w.writeInt(q.actualVersion);w.flush();return b.toByteArray();}
    public static Result result(byte[] b)throws IOException{DataInputStream r=new DataInputStream(new ByteArrayInputStream(b));check(r);return new Result(readStr(r),readStr(r),r.readLong(),r.readInt());}
}
