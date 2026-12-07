#!/usr/bin/env python3
"""Build-time changes for DBC14's independent Android display host.
Keeps the GPL Termux:X11 engine and credits, not Winlator. Companion installs
under distinct paths. A matching CI test certificate is required, never the
upstream publicly shared signing key. Not a final standalone game APK.
"""
import argparse
from pathlib import Path
import os
import re
from patch_x11 import patch as patch_touch

APP_ID = "com.dbc14.xtremexbd"
DEV_ID = APP_ID + ".dev"
PACKAGE = "dbc14-x11-host"

def replace_once(path, old, new):
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        raise ValueError("Unexpected upstream anchor in " + str(path) + ": " + old[:100])
    path.write_text(text.replace(old, new), encoding="utf-8")

def patch(root, release=False, version_code=1001):
    app_id = APP_ID if release else DEV_ID
    if not 1 <= version_code <= 2100000000: raise ValueError("Invalid Android version code")
    root = Path(root).resolve(strict=True)
    patch_touch(root)
    app = root / "lorie-app/build.gradle"
    replace_once(app, 'applicationId "com.termux.x11"', 'applicationId "' + app_id + '"')
    replace_once(app, '        versionCode 15', '        versionCode '+str(version_code))
    replace_once(app, '        versionName termuxX11VersionName', '        versionName "0.4-direct-host-'+str(version_code)+'"')
    replace_once(app, """        storeFile file('testkey_untrusted.jks')
        keyAlias 'alias'
        storePassword 'xrj45yWGLbsO7W0v'
        keyPassword 'xrj45yWGLbsO7W0v'""", """        storeFile file(System.getenv('DBC14_HOST_KEYSTORE') ?: 'missing-direct-host-test-key.p12')
        keyAlias 'direct-host'
        storePassword System.getenv('DBC14_HOST_KEY_PASSWORD')
        keyPassword System.getenv('DBC14_HOST_KEY_PASSWORD')""")
    # Only the default flavor is built. Do not use sharedUid or the original
    # Termux signature, which would require a different trust relationship.
    replace_once(app, '        targetSdkVersion 34\n        versionCode '+str(version_code),
                 '        targetSdkVersion 34\n        ndk { abiFilters "arm64-v8a" }\n        versionCode '+str(version_code))
    # Install native executable files via PackageManager rather than exec from writable app data.
    replace_once(app, '    compileOptions.sourceCompatibility JavaVersion.VERSION_1_9',
                 '    packagingOptions.jniLibs.useLegacyPackaging = true\n    packagingOptions.jniLibs.keepDebugSymbols += ["**/libdbc14_*.so"]\n    compileOptions.sourceCompatibility JavaVersion.VERSION_1_9'.replace('\\n','\n'))
    library = root / "lorie/build.gradle"
    replace_once(library, '        targetSdkVersion 34\n        buildConfigField',
                 '        targetSdkVersion 34\n        ndk { abiFilters "arm64-v8a" }\n        buildConfigField')
    loader = root / "shell-loader/build.gradle"
    replace_once(loader, 'ext.targetApplicationId = "com.termux.x11"',
                 'ext.targetApplicationId = "' + app_id + '"')
    replace_once(loader, 'android.defaultConfig.buildConfigField "int", "SIGNATURE", String.valueOf(Arrays.hashCode(keyStore.getCertificate(signingConfig.keyAlias).getEncoded()))',
                 'android.defaultConfig.buildConfigField "String", "CERT_SHA256", "\\\"" + java.security.MessageDigest.getInstance("SHA-256").digest(keyStore.getCertificate(signingConfig.keyAlias).getEncoded()).encodeHex().toString() + "\\\""')
    java = root / "shell-loader/src/main/java/com/termux/x11/Loader.java"
    replace_once(java,
                 '            assert targetInfo != null : BuildConfig.packageNotInstalledErrorText;\n            assert targetInfo.signatures.length == 1 && BuildConfig.SIGNATURE == targetInfo.signatures[0].hashCode() : BuildConfig.packageSignatureMismatchErrorText;',
                 """            if (targetInfo == null)
                throw new SecurityException("Install the matching DBC14 Direct Host test APK.");
            if (!BuildConfig.APPLICATION_ID.equals(targetInfo.packageName) || targetInfo.signatures == null || targetInfo.signatures.length != 1)
                throw new SecurityException("Unexpected Direct Host package or certificate count.");
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(targetInfo.signatures[0].toByteArray());
            StringBuilder actual = new StringBuilder(64);
            for (byte b : digest) actual.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            if (!BuildConfig.CERT_SHA256.equals(actual.toString()))
                throw new SecurityException("Direct Host certificate mismatch. Use the host and companion from the same build.");""")
    # Explicit checks above run even if Java assertions are disabled.
    replace_once(java, '        cls = cls != null ? cls : BuildConfig.CLASS_ID;',
                 '        cls = cls != null ? cls : BuildConfig.CLASS_ID;\n        if (!BuildConfig.CLASS_ID.equals(cls) && !"com.termux.x11.LoriePreferences$Receiver".equals(cls)) { System.err.println("Unsupported Direct Host entry point."); return; }')
    companion = root / "shell-loader/companion-package.gradle"
    replace_once(companion, "def pkgName = 'termux-x11-nightly'", "def pkgName = '" + PACKAGE + "'")
    replace_once(companion, "def pkgDescription = 'Companion package for termux-x11 app'", "def pkgDescription = 'DBC14 Direct Host experimental companion'")
    replace_once(companion, "def pkgHomepage = 'https://github.com/termux/termux-x11'", "def pkgHomepage = 'https://github.com/helal-c/dbc14apk/tree/direct-runtime/direct-runtime'")
    replace_once(companion, "def scripts = ['termux-x11', 'termux-x11-preference']", "def scripts = ['dbc14-x11', 'dbc14-x11-preference']")
    text = companion.read_text(encoding="utf-8")
    if text.count("/libexec/termux-x11/loader.apk") != 2:
        raise ValueError("Unexpected companion loader paths")
    text = text.replace("/libexec/termux-x11/loader.apk","/libexec/dbc14-x11/loader.apk")
    text = text.replace("replaces = termux-x11\nconflict = termux-x11\nprovides = termux-x11\n", "")
    companion.write_text(text, encoding="utf-8")
    scripts = root / "shell-loader/scripts"
    for name in ("termux-x11", "termux-x11-preference"):
        old = scripts / (name + ".in")
        data = old.read_text(encoding="utf-8")
        if data.count("/libexec/termux-x11/loader.apk") != 1:
            raise ValueError("Unexpected shell loader path")
        new = scripts / (name.replace("termux-x11","dbc14-x11") + ".in")
        new.write_text(data.replace("/libexec/termux-x11/loader.apk", "/libexec/dbc14-x11/loader.apk"), encoding="utf-8")
        old.unlink()
    # Brand visible UI while retaining upstream About, credits and help.
    strings = root / "lorie/src/main/res/values/strings.xml"
    replace_once(strings, '<!ENTITY TERMUX_X11_APP_NAME "Termux:X11">', '<!ENTITY TERMUX_X11_APP_NAME "DBC14 Direct Host">')
    replace_once(strings, '<string name="not_connected">Not connected</string>',
                 '<string name="not_connected">DBC14 Direct Host - start the matching runtime session</string>')
    manifest = root / "lorie/src/main/AndroidManifest.xml"
    # The game-specific host is landscape. Preserve upstream display internals.
    replace_once(manifest, '            android:launchMode="singleInstance"\n',
                 '            android:launchMode="singleInstance"\n            android:screenOrientation="sensorLandscape"\n')
    replace_once(manifest, '            android:documentLaunchMode="intoExisting"\n',
                 '            android:documentLaunchMode="intoExisting"\n            android:screenOrientation="sensorLandscape"\n')
    prefs = root / "lorie/src/main/res/xml/preferences.xml"
    for key,old,new in (
        ("fullscreen","false","true"),("hideCutout","false","true"),
        ("displayStretch","false","true"),("forceOrientation","auto","landscape"),
        ("showAdditionalKbd","true","false"),("adjustHeightForEK","true","false"),
    ):
        replace_once(prefs,'app:key="'+key+'" app:defaultValue="'+old+'"',
                     'app:key="'+key+'" app:defaultValue="'+new+'"')
    # Make the update entry available when no game/display session is connected.
    activity=root/"lorie/src/main/java/com/termux/x11/MainActivity.java"
    replace_once(activity,
        '        frm = findViewById(R.id.frame);',
        '        frm = findViewById(R.id.frame);\n'
        '        android.widget.Button directUpdate = new android.widget.Button(this);\n'
        '        directUpdate.setText("Install app update");\n'
        '        directUpdate.setOnClickListener(v -> { if (!getLorieView().connected()) startActivity(new Intent(this, com.dbc14.direct.DirectUpdateActivity.class)); });\n'
        '        ((android.widget.LinearLayout)findViewById(R.id.stub)).addView(directUpdate);')
    # The updater has a narrow FileProvider rather than exposing all app files.
    replace_once(manifest,'    <uses-permission android:name="android.permission.INTERNET" />',
        '    <uses-permission android:name="android.permission.INTERNET" />\n    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />')
    replace_once(manifest,'        <activity\n            android:name=".MainActivity"',
        '        <provider android:name="com.dbc14.direct.DirectUpdateProvider" android:authorities="${applicationId}.direct.update" android:exported="false" android:grantUriPermissions="true">\n'
        '            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/direct_update_paths"/>\n'
        '        </provider>\n'
        '        <activity android:name="com.dbc14.direct.DirectUpdateActivity" android:exported="false" android:screenOrientation="sensorLandscape"/>\n'
        '        <activity\n            android:name=".MainActivity"'.replace(r"\$","$"))
    resource=root/"lorie/src/main/res/xml/direct_update_paths.xml"
    resource.write_text('<?xml version="1.0" encoding="utf-8"?><paths xmlns:android="http://schemas.android.com/apk/res/android"><cache-path name="verified_update" path="direct-update/"/></paths>',encoding="utf-8")
    import shutil
    java=root/"lorie/src/main/java/com/dbc14/direct"
    for name in ("DirectUpdateActivity.java","DirectUpdateProvider.java","DirectRuntimeAssets.java","DirectGameFiles.java","DirectGameImportActivity.java","DirectDiagnosticsActivity.java"):
        shutil.copy2(Path(__file__).resolve().parent/"android/com/dbc14/direct"/name,java/name)
    from patch_embedded import patch as patch_embedded
    patch_embedded(root)
    print("Direct Host:", app_id, "versionCode",version_code,"immersive adaptive display, verified updater and embedded display self-test")

if __name__ == "__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("checkout", type=Path)
    p.add_argument("--release-id",action="store_true")
    p.add_argument("--version-code",type=int,default=1001)
    a=p.parse_args()
    patch(a.checkout,a.release_id,a.version_code)
