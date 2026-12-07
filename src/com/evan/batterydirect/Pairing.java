package com.evan.batterydirect;

/** Versioned, app-only QR payload. It never contains a URL, label or network address. */
final class Pairing {
    private static final String PREFIX = "VEXBAT:1:";
    final int slot;
    final String token;

    private Pairing(int slot, String token) {
        this.slot = slot;
        this.token = token;
    }

    static String encode(int slot, String token) {
        if (Selection.bit(slot) == 0 || token == null || !Protocol.valid(token))
            throw new IllegalArgumentException("Invalid pairing");
        return PREFIX + slot + ":" + token;
    }

    static Pairing decode(String text) {
        if (text == null || text.length() > PREFIX.length() + 19 || !text.startsWith(PREFIX))
            return null;
        String[] parts = text.substring(PREFIX.length()).split(":", -1);
        if (parts.length != 2 || !parts[0].matches("[1-9]|1[0-6]") || !Protocol.valid(parts[1]))
            return null;
        return new Pairing(Integer.parseInt(parts[0]), parts[1]);
    }

    static final class TabletRoute {
        final String key;
        final boolean qr,control;

        TabletRoute(String key,boolean qr,boolean control){this.key=key;this.qr=qr;this.control=control;}
    }

    /** The private QR can add a route without granting control to a shared event credential. */
    static TabletRoute[] tabletRoutes(boolean qrOnly,String qrToken,String event,boolean eventOptIn){
        boolean validQr=qrToken!=null&&Protocol.valid(qrToken);
        if(qrOnly)return validQr?new TabletRoute[]{new TabletRoute(qrToken,true,true)}:new TabletRoute[0];
        if(event==null||!Protocol.valid(event))return new TabletRoute[0];
        TabletRoute manual=new TabletRoute(event,false,eventOptIn);
        if(!validQr||event.equals(qrToken))return new TabletRoute[]{manual};
        return new TabletRoute[]{manual,new TabletRoute(qrToken,true,true)};
    }

    static final class Routes {
        private final String[] tokens;
        private final String[] groups = new String[17];
        private final String manual;
        private final String manualGroup;
        Routes(String manual, String[] tokens) {
            this.manual = Protocol.valid(manual) ? manual : null;
            manualGroup = this.manual == null ? null : Protocol.group(manual);
            this.tokens = tokens.clone();
            for (int slot = 1; slot <= 16; slot++)
                if (tokens[slot] != null) groups[slot] = Protocol.group(tokens[slot]);
        }

        String token(int slot) { return tokens[slot] == null ? manual : tokens[slot]; }

        int slotOf(String serviceName) {
            for (int slot = 1; slot <= 16; slot++)
                if (groups[slot] != null && Selection.slotOf(serviceName, groups[slot]) == slot)
                    return slot;
            if (manualGroup == null) return 0;
            int slot = Selection.slotOf(serviceName, manualGroup);
            return slot != 0 && tokens[slot] == null ? slot : 0;
        }
    }
}
