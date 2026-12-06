package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.util.function.IntUnaryOperator;

/** One authenticated, slot-bound command per connection. The tablet issues a fresh challenge. */
final class AwakeProtocol {
    static final int MAGIC=0x56424132;
    static final int QUERY=0, ENABLE=1, DISABLE=2;
    static final int UNSUPPORTED=-1, OPT_IN=0, OFF=1, ON=2, SCREEN_OFF=3, UNAVAILABLE=4;

    static final class Result {
        final Protocol.Reading reading;
        final int state;
        Result(Protocol.Reading reading,int state){this.reading=reading;this.state=state;}
    }

    private static byte[] context(int direction,byte[] client,byte[] server){
        byte[] c=new byte[25];
        c[0]=(byte)direction;
        System.arraycopy(client,0,c,1,12);
        System.arraycopy(server,0,c,13,12);
        return c;
    }

    static Result request(InetAddress addr,int port,String key,int expectedSlot,int action) throws Exception{
        try(Socket socket=Protocol.connect(addr,port)){
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            byte[] client=Protocol.nonce(), server=new byte[12];
            out.writeInt(MAGIC);out.write(client);out.flush();
            in.readFully(server);
            Protocol.writeFrame(out,key,context(1,client,server),new byte[]{(byte)expectedSlot,(byte)action});
            DataInputStream body=new DataInputStream(new ByteArrayInputStream(Protocol.readFrame(in,key,context(2,client,server))));
            Protocol.Reading reading=Protocol.readReading(body);
            int state=body.readUnsignedByte();
            if(reading.slot!=expectedSlot||state>UNAVAILABLE||body.available()!=0)throw new IOException("Invalid tablet response");
            return new Result(reading,state);
        }
    }

    static void serve(Socket socket,String key,Protocol.Reading reading,IntUnaryOperator control) throws Exception{
        socket.setSoTimeout(1200);
        DataInputStream in=new DataInputStream(socket.getInputStream());
        DataOutputStream out=new DataOutputStream(socket.getOutputStream());
        reply(in.readInt(),in,out,key,reading,control);
    }

    static void reply(int magic,DataInputStream in,DataOutputStream out,String key,
                      Protocol.Reading reading,IntUnaryOperator control) throws Exception{
        if(magic==Protocol.READ_MAGIC){Protocol.replyReading(in,out,key,reading);return;}
        if(magic!=MAGIC)return;
        byte[] client=new byte[12], server=Protocol.nonce();
        in.readFully(client);out.write(server);out.flush();
        byte[] command=Protocol.readFrame(in,key,context(1,client,server));
        if(command.length!=2||command[0]!=reading.slot||command[1]<QUERY||command[1]>DISABLE)return;
        int state=control.applyAsInt(command[1]);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream body=new DataOutputStream(bytes);
        Protocol.writeReading(body,reading);body.writeByte(state);
        Protocol.writeFrame(out,key,context(2,client,server),bytes.toByteArray());
    }
}
