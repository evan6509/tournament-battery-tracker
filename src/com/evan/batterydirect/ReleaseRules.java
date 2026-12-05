package com.evan.batterydirect;

import java.net.URI;
import java.util.regex.*;
final class ReleaseRules {
    static final String REPO="evan6509/tournament-battery-tracker";
    static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    private static final Pattern STABLE=Pattern.compile("v(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})");
    static int[] version(String tag){
        Matcher m=STABLE.matcher(tag.startsWith("v")?tag:"v"+tag);
        if(!m.matches())return null;
        return new int[]{Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3))};
    }
    static boolean newer(String latest,String installed){
        int[] a=version(latest),b=version(installed);if(a==null||b==null)return false;
        for(int i=0;i<3;i++)if(a[i]!=b[i])return a[i]>b[i];
        return false;
    }
    static String apkName(String tag){return "Tournament-Battery-Direct-"+tag+".apk";}
    static String expected(String tag){return "https://github.com/"+REPO+"/releases/download/"+tag+"/"+apkName(tag);}
    static boolean safeRedirect(URI url){
        return "https".equals(url.getScheme()) && url.getUserInfo()==null && (url.getPort()==-1||url.getPort()==443) &&
            ("release-assets.githubusercontent.com".equals(url.getHost())||"objects.githubusercontent.com".equals(url.getHost()));
    }
}
