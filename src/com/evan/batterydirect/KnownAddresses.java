package com.evan.batterydirect;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Where each tablet last gave an authenticated reading. Reopening the dashboard can ask there
 * at once while discovery runs. An entry is only a hint: it never counts as a reading, and a
 * reply from it must pass the same key and slot checks as any other.
 */
final class KnownAddresses {
    static final int MAX=64;
    static final long KEEP_MS=12*60*60_000L;

    static final class Entry {
        final String service,host;
        final int port;
        final long at;
        Entry(String service,String host,int port,long at){this.service=service;this.host=host;this.port=port;this.at=at;}
        /** The host is always a numeric literal, so this never performs a DNS lookup. */
        InetAddress address() throws UnknownHostException{return InetAddress.getByName(host);}
        boolean at(InetAddress address,int port){return port==this.port&&host.equals(address.getHostAddress());}
    }

    private final Map<String,Entry> entries=new HashMap<>();

    void confirmed(String service,InetAddress address,int port,long at){
        put(new Entry(service,address.getHostAddress(),port,at));
    }
    private void put(Entry entry){
        entries.put(entry.service,entry);
        if(entries.size()>MAX)
            entries.remove(Collections.min(entries.values(),Comparator.comparingLong((Entry e)->e.at)).service);
    }
    private static boolean usable(Entry entry,long now){return entry.at<=now&&now-entry.at<=KEEP_MS;}

    List<Entry> recent(long now){
        List<Entry> result=new ArrayList<>();
        for(Entry entry:entries.values())if(usable(entry,now))result.add(entry);
        return result;
    }

    String save(long now){
        StringBuilder out=new StringBuilder();
        for(Entry e:recent(now))
            out.append(Base64.getUrlEncoder().withoutPadding().encodeToString(e.service.getBytes(StandardCharsets.UTF_8)))
                .append(',').append(e.host).append(',').append(e.port).append(',').append(e.at).append('\n');
        return out.toString();
    }

    private static boolean numeric(String host){
        return host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")||
            host.indexOf(':')>=0&&host.matches("[0-9A-Fa-f:.]{2,45}(%[A-Za-z0-9_.-]{1,32})?");
    }

    static KnownAddresses load(String saved,long now){
        KnownAddresses known=new KnownAddresses();
        if(saved.length()>50_000)return known;
        for(String line:saved.split("\n")){
            String[] fields=line.split(",",-1);
            if(fields.length!=4||!numeric(fields[1]))continue;
            try{
                Entry entry=new Entry(new String(Base64.getUrlDecoder().decode(fields[0]),StandardCharsets.UTF_8),
                    fields[1],Integer.parseInt(fields[2]),Long.parseLong(fields[3]));
                if(entry.port>=1&&entry.port<=65535&&!entry.service.isEmpty()&&usable(entry,now))known.put(entry);
            }catch(IllegalArgumentException ignored){/* Skip one damaged line, not the whole list. */}
        }
        return known;
    }
}
