package com.evan.batterydirect;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

final class Updates {
    private static final long MAX_APK=32L*1024*1024;
    static final String FILE="tournament-battery-update.apk";
    static final class Release {
        final String tag,url,notes,digest;
        Release(String t,String u,String n,String d){tag=t;url=u;notes=n;digest=d;}
    }
    @SuppressWarnings("deprecation")
    static String installed(Context c) throws Exception{
        return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;
    }
    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(8000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent","TournamentBatteryDirect");
        return c;
    }
    static Release latest() throws Exception {
        HttpURLConnection c=open(ReleaseRules.API);
        c.setRequestProperty("Accept","application/vnd.github+json");
        try{
            int status=c.getResponseCode();
            if(status==404)throw new IOException("No stable release is published yet.");
            if(status!=200)throw new IOException("GitHub returned "+status+". Try again later.");
            byte[] bytes;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                transfer(in,out,2*1024*1024,null);bytes=out.toByteArray();
            }
            JSONObject j=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            String tag=j.getString("tag_name");
            if(!tag.startsWith("v")||ReleaseRules.version(tag)==null||j.optBoolean("draft")||j.optBoolean("prerelease"))throw new IOException("No stable release found.");
            JSONArray a=j.getJSONArray("assets");
            for(int i=0;i<a.length();i++){
                JSONObject x=a.getJSONObject(i);
                if(ReleaseRules.apkName(tag).equals(x.optString("name")) && ReleaseRules.expected(tag).equals(x.optString("browser_download_url"))){
                    String digest=x.optString("digest","");
                    if(!digest.matches("sha256:[0-9a-f]{64}"))throw new IOException("Release is missing its APK checksum.");
                    String notes=j.optString("body","").replaceAll("(?s)<!--.*?-->","").trim();
                    if(notes.length()>2400)notes=notes.substring(0,2400)+"…";
                    return new Release(tag,ReleaseRules.expected(tag),notes,digest.substring(7));
                }
            }
            throw new IOException("The release is missing its APK.");
        }finally{c.disconnect();}
    }
    static File staged(Context c){return new File(c.getCacheDir(),FILE);}
    static void download(Context c,Release r) throws Exception{
        File temp=new File(c.getCacheDir(),"tournament-battery-partial.apk");
        try{
            HttpURLConnection dl=open(r.url);
            try{
                int status=dl.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){
                    URI to=new URI(dl.getHeaderField("Location"));dl.disconnect();
                    if(!ReleaseRules.safeRedirect(to))throw new IOException("Unexpected download host.");
                    dl=open(to.toString());status=dl.getResponseCode();
                }
                if(status!=200)throw new IOException("Download failed ("+status+").");
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                try(InputStream in=dl.getInputStream();FileOutputStream out=new FileOutputStream(temp)){
                    transfer(in,out,MAX_APK,md);
                }
                StringBuilder hex=new StringBuilder();
                for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
                if(!hex.toString().equals(r.digest))throw new IOException("APK checksum did not match.");
                verify(c,temp,r.tag);
                if(!temp.renameTo(staged(c)))throw new IOException("Cannot save verified APK.");
            }finally{dl.disconnect();}
        }finally{temp.delete();}
    }
    private static void transfer(InputStream in,OutputStream out,long max,MessageDigest md)throws IOException{
        byte[] b=new byte[8192];long total=0;int n;
        while((n=in.read(b))!=-1){
            if((total+=n)>max)throw new IOException("Download exceeds size limit.");
            out.write(b,0,n);if(md!=null)md.update(b,0,n);
        }
    }
    @SuppressWarnings("deprecation")
    static void verify(Context c,File apk,String tag)throws Exception{
        PackageManager pm=c.getPackageManager();
        boolean modern=Build.VERSION.SDK_INT>=28;
        int installedFlags=modern?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        // Android 9/10's archive parser collects certificates only when GET_SIGNATURES
        // is set, even though GET_SIGNING_CERTIFICATES is needed to return SigningInfo.
        // Use modern current signers when available; never skip signature verification.
        int archiveFlags=installedFlags|PackageManager.GET_SIGNATURES;
        PackageInfo current=pm.getPackageInfo(c.getPackageName(),installedFlags);
        PackageInfo next=pm.getPackageArchiveInfo(apk.getAbsolutePath(),archiveFlags);
        if(next==null)throw new IOException("Android could not read the downloaded APK.");
        if(!c.getPackageName().equals(next.packageName)||next.versionName==null||
            !Arrays.equals(ReleaseRules.version(tag),ReleaseRules.version(next.versionName)))
            throw new IOException("The APK package or release version did not match.");
        long nextCode=modern?next.getLongVersionCode():next.versionCode;
        long currentCode=modern?current.getLongVersionCode():current.versionCode;
        if(nextCode<=currentCode)
            throw new IOException("The downloaded APK is not newer than the installed app.");
        Signature[] a=signers(current,modern),b=signers(next,modern);
        if(a==null||b==null||a.length==0||b.length==0)
            throw new IOException("Android could not read the app’s signing certificate.");
        if(!new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))
            throw new IOException("The APK signing certificate does not match the installed app.");
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info,boolean modern){
        return modern?(info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()):info.signatures;
    }
}
