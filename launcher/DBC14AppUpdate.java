package com.winlator;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.nio.file.*;

/** User-initiated, authenticated update path. Android still requires installation approval. */
final class DBC14AppUpdate {
    private static final String API = "https://api.github.com/repos/helal-c/dbc14apk/releases/latest";
    private static final String PREFIX = "https://github.com/helal-c/dbc14apk/releases/download/";
    private static final long MAX = 500L * 1024 * 1024;
    static final class Release {
        final String tag, url, hash;
        final long size;
        Release(String t, String u, String h, long s) { tag=t; url=u; hash=h; size=s; }
    }

    private static boolean allowed(URL url) {
        String host=url.getHost();
        return "https".equals(url.getProtocol()) && url.getUserInfo()==null && (url.getPort()==-1 || url.getPort()==443)
            && ("api.github.com".equals(host) || "github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host));
    }

    private static HttpURLConnection connect(String address) throws IOException {
        URL url = new URL(address);
        for (int i=0;i<5;i++) {
            if (!allowed(url)) throw new IOException("Unexpected update download host.");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000); c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent","DBC14-Android-Updater");
            int code=c.getResponseCode();
            if (code==301 || code==302 || code==303 || code==307 || code==308) {
                String location=c.getHeaderField("Location"); c.disconnect();
                if (location==null) throw new IOException("Missing redirect.");
                url=new URL(url,location); continue;
            }
            if (code!=200) { c.disconnect(); throw new IOException(code==404?"No public signed release is available yet.":"GitHub returned HTTP "+code); }
            return c;
        }
        throw new IOException("Too many redirects.");
    }

    private static String hex(byte[] bytes) {
        StringBuilder b=new StringBuilder();
        for (byte x:bytes) b.append(String.format(Locale.ROOT,"%02x",x&255));
        return b.toString();
    }

    static Release check() throws Exception {
        HttpURLConnection c=connect(API);
        JSONObject release;
        try (InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[8192]; int n;
            while ((n=in.read(b))!=-1) { if (out.size()+n>2*1024*1024) throw new IOException("Release metadata too large."); out.write(b,0,n); }
            release=new JSONObject(out.toString("UTF-8"));
        } finally { c.disconnect(); }
        JSONArray assets=release.getJSONArray("assets");
        for (int i=0;i<assets.length();i++) {
            JSONObject asset=assets.getJSONObject(i);
            if (!"DBC14-Mobile.apk".equals(asset.optString("name"))) continue;
            String url=asset.optString("browser_download_url"), digest=asset.optString("digest");
            long size=asset.optLong("size");
            if (!url.startsWith(PREFIX) || !digest.matches("sha256:[0-9a-fA-F]{64}") || size<=0 || size>MAX)
                throw new IOException("Release lacks verified download metadata.");
            return new Release(release.getString("tag_name"),url,digest.substring(7).toLowerCase(Locale.ROOT),size);
        }
        throw new IOException("Latest release has no supported APK asset.");
    }

    private static Set<String> signers(PackageInfo info) throws Exception {
        Signature[] signatures = Build.VERSION.SDK_INT>=28
            ? (info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()) : info.signatures;
        if (signatures==null || signatures.length==0) throw new IOException("No APK signing certificate.");
        Set<String> result=new HashSet<>();
        for (Signature s:signatures) result.add(hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())));
        return result;
    }

    static File download(Context context, Release release) throws Exception {
        File dir=new File(context.getFilesDir(),"dbc14-update");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create update directory.");
        File partial=File.createTempFile("download-",".apk",dir);
        HttpURLConnection c=null;
        try {
            c=connect(release.url);
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            long total=0;
            try (InputStream in=new BufferedInputStream(c.getInputStream()); OutputStream out=new BufferedOutputStream(new FileOutputStream(partial))) {
                byte[] b=new byte[65536]; int n;
                while ((n=in.read(b))!=-1) { total+=n; if(total>release.size || total>MAX)throw new IOException("Unexpected APK size."); digest.update(b,0,n);out.write(b,0,n); }
            }
            if(total!=release.size || !hex(digest.digest()).equals(release.hash))throw new IOException("APK integrity verification failed.");
            PackageManager pm=context.getPackageManager();
            int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            PackageInfo installed=pm.getPackageInfo(context.getPackageName(),flags);
            PackageInfo apk=pm.getPackageArchiveInfo(partial.getAbsolutePath(),flags);
            if(apk==null || !context.getPackageName().equals(apk.packageName))throw new IOException("APK is not this application.");
            long oldVersion=Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
            long newVersion=Build.VERSION.SDK_INT>=28?apk.getLongVersionCode():apk.versionCode;
            if(newVersion<=oldVersion)throw new IOException("Already up to date or release is older.");
            if(!signers(installed).equals(signers(apk)))throw new IOException("Different signing key; automatic replacement is unsafe. Back up saves and use the official repository build manually.");
            File verified=new File(dir,"DBC14-Mobile.apk");
            Files.move(partial.toPath(),verified.toPath(),StandardCopyOption.REPLACE_EXISTING);
            return verified;
        } finally { if(c!=null)c.disconnect(); Files.deleteIfExists(partial.toPath()); }
    }

    static void install(Context context,File apk) {
        Uri uri=FileProvider.getUriForFile(context,"com.winlator.FileProvider",apk);
        Intent intent=new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri,"application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }
}
