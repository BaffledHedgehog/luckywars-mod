package me.skywars2.proxy;

import java.io.*;
import java.util.UUID;
import java.util.regex.Pattern;

/** Small bounded backend/proxy administrative protocol. Never transports passwords. */
public final class AuthWire {
    public static final String REQUEST="skywars2:admin_unregister_v1",REPLY="skywars2:admin_unregister_result_v1";
    public static final UUID CONSOLE=new UUID(0,0);
    public static final int MAX_REQUEST=80,MAX_REPLY=4096,MAX_TEXT=1024;
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9_]{1,16}");
    private AuthWire() {}
    public static boolean validName(String name){return name!=null&&NAME.matcher(name).matches();}
    public record Request(UUID id,UUID actor,boolean console,String name){
        public Request {if(id==null||actor==null||!validName(name)||console!=actor.equals(CONSOLE))throw new IllegalArgumentException("Invalid unregister request");}
    }
    public record Reply(UUID id,boolean ok,String message){
        public Reply {if(id==null||message==null||message.length()>MAX_TEXT)throw new IllegalArgumentException("Invalid unregister response");}
    }
    public static byte[] encode(Request p){return write(out->{out.writeByte(1);uuid(out,p.id);uuid(out,p.actor);out.writeBoolean(p.console);out.writeUTF(p.name);});}
    public static byte[] encode(Reply p){return write(out->{out.writeByte(1);uuid(out,p.id);out.writeBoolean(p.ok);out.writeUTF(p.message);});}
    public static Request request(byte[] bytes)throws IOException{
        var in=read(bytes,MAX_REQUEST);version(in);var result=new Request(uuid(in),uuid(in),bool(in),in.readUTF());end(in);return result;
    }
    public static Reply reply(byte[] bytes)throws IOException{
        var in=read(bytes,MAX_REPLY);version(in);var result=new Reply(uuid(in),bool(in),in.readUTF());end(in);return result;
    }
    private static DataInputStream read(byte[] b,int max)throws IOException{if(b.length>max)throw new IOException("Payload too large");return new DataInputStream(new ByteArrayInputStream(b));}
    private static void version(DataInputStream in)throws IOException{if(in.readUnsignedByte()!=1)throw new IOException("Unsupported protocol");}
    private static boolean bool(DataInputStream in)throws IOException{int b=in.readUnsignedByte();if(b>1)throw new IOException("Invalid boolean");return b==1;}
    private static void end(DataInputStream in)throws IOException{if(in.available()!=0)throw new IOException("Trailing payload");}
    private static UUID uuid(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
    private static void uuid(DataOutputStream out,UUID id)throws IOException{out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
    private interface Writer {void write(DataOutputStream out)throws IOException;}
    private static byte[] write(Writer writer){try{var b=new ByteArrayOutputStream();writer.write(new DataOutputStream(b));return b.toByteArray();}catch(IOException e){throw new UncheckedIOException(e);}}
}
