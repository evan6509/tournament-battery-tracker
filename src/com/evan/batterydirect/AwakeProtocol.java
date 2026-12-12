package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.util.function.IntUnaryOperator;
import java.util.function.IntSupplier;

/** One authenticated, slot-bound command per connection. The tablet issues a fresh challenge. */
final class AwakeProtocol {
    static final int MAGIC=0x56424132, TRANSPORT_MAGIC=0x56424133;
    static final int UNKNOWN=0, WIFI=1, ETHERNET=2;

    static String transportLabel(int transport){
        return transport==WIFI?"Wi-Fi":transport==ETHERNET?"Ethernet":"Network type unknown";
    }
    static final int QUERY=0, ENABLE=1, DISABLE=2;
    static final int UNSUPPORTED=-1, OPT_IN=0, OFF=1, ON=2, SCREEN_OFF=3, UNAVAILABLE=4;

    static final class Result {
        final Protocol.Reading reading;
        final int state,transport;
        Result(Protocol.Reading reading,int state){this(reading,state,UNKNOWN);}
        Result(Protocol.Reading reading,int state,int transport){
            this.reading=reading;this.state=state;this.transport=transport;
        }
    }

    private static byte[] context(int direction,byte[] client,byte[] server){
        byte[] c=new byte[25];
        c[0]=(byte)direction;
        System.arraycopy(client,0,c,1,12);
        System.arraycopy(server,0,c,13,12);
        return c;
    }

    private static final class OldVersion extends IOException {
        OldVersion(IOException cause){super(cause);}
    }

    static Result request(InetAddress addr,int port,String key,int expectedSlot,int action) throws Exception{
        try{return request(addr,port,key,expectedSlot,action,true);}
        catch(OldVersion ignored){return request(addr,port,key,expectedSlot,action,false);}
    }

    private static Result request(InetAddress addr,int port,String key,int expectedSlot,int action,boolean transport) throws Exception{
        try(Socket socket=Protocol.connect(addr,port)){
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            byte[] client=Protocol.nonce(), server=new byte[12];
            out.writeInt(transport?TRANSPORT_MAGIC:MAGIC);out.write(client);out.flush();
            // Older reporters close immediately on an unknown magic. Never retry
            // an action after we have sent its authenticated command.
            int first;
            try{first=in.read();}
            catch(SocketException closed){
                if(transport)throw new OldVersion(closed);
                throw closed;
            }
            if(first<0){
                EOFException end=new EOFException();
                if(transport)throw new OldVersion(end);
                throw end;
            }
            server[0]=(byte)first;in.readFully(server,1,server.length-1);
            Protocol.writeFrame(out,key,context(1,client,server),new byte[]{(byte)expectedSlot,(byte)action});
            DataInputStream body=new DataInputStream(new ByteArrayInputStream(Protocol.readFrame(in,key,context(2,client,server))));
            Protocol.Reading reading=Protocol.readReading(body);
            int state=body.readUnsignedByte();
            int link=transport?body.readUnsignedByte():UNKNOWN;
            if(reading.slot!=expectedSlot||state>UNAVAILABLE||body.available()!=0)throw new IOException("Invalid tablet response");
            return new Result(reading,state,link==WIFI||link==ETHERNET?link:UNKNOWN);
        }
    }

    static void serve(Socket socket,String key,Protocol.Reading reading,IntUnaryOperator control) throws Exception{
        serve(socket,key,reading,control,()->UNKNOWN);
    }

    static void serve(Socket socket,String key,Protocol.Reading reading,IntUnaryOperator control,
                      IntSupplier transport) throws Exception{
        socket.setSoTimeout(1200);
        DataInputStream in=new DataInputStream(socket.getInputStream());
        DataOutputStream out=new DataOutputStream(socket.getOutputStream());
        int magic=in.readInt();
        if(magic==Protocol.READ_MAGIC){Protocol.replyReading(in,out,key,reading);return;}
        boolean withTransport=magic==TRANSPORT_MAGIC;
        if(magic!=MAGIC&&!withTransport)return;
        byte[] client=new byte[12], server=Protocol.nonce();
        in.readFully(client);out.write(server);out.flush();
        byte[] command=Protocol.readFrame(in,key,context(1,client,server));
        if(command.length!=2||command[0]!=reading.slot||command[1]<QUERY||command[1]>DISABLE)return;
        int state=control.applyAsInt(command[1]);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream body=new DataOutputStream(bytes);
        Protocol.writeReading(body,reading);body.writeByte(state);
        if(withTransport)body.writeByte(transport.getAsInt());
        Protocol.writeFrame(out,key,context(2,client,server),bytes.toByteArray());
    }
}
