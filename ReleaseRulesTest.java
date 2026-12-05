package com.evan.batterydirect;
import java.net.URI;
public class ReleaseRulesTest {
    public static void main(String[] args) throws Exception{
        if(!ReleaseRules.newer("v0.10.0","0.9.0")||
           ReleaseRules.newer("v0.3.0","0.3.0")||
           ReleaseRules.newer("v0.2.0","0.3.0")||
           ReleaseRules.newer("v0.4.0-beta","0.3.0"))throw new AssertionError("version ordering");
        if(!ReleaseRules.expected("v0.3.0").endsWith("/v0.3.0/Tournament-Battery-Direct-v0.3.0.apk"))throw new AssertionError("asset");
        if(!ReleaseRules.safeRedirect(new URI("https://release-assets.githubusercontent.com/download?token=test"))||
           ReleaseRules.safeRedirect(new URI("https://release-assets.githubusercontent.com.example.org/download"))||
           ReleaseRules.safeRedirect(new URI("https://x@release-assets.githubusercontent.com/download"))||
           ReleaseRules.safeRedirect(new URI("http://release-assets.githubusercontent.com/download")))throw new AssertionError("redirect");
        System.out.println("PASS: release ordering, prerelease rejection, asset naming and HTTPS redirect allowlist.");
    }
}
