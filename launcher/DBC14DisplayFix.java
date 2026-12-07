package com.winlator;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.winlator.container.Container;

/** Match the game's graphics INI to the Wine desktop without changing saves. */
final class DBC14DisplayFix {
    private static final String GAME = "My Games/Don Bradman Cricket 14/config.ini";
    private static final String DEFAULT_INI =
        "; screen resolution\nwidth=1280\nheight=720\n\n; graphics quality\n"+
        "characters=1\nvsync=0\nanisotropy=4\nenvironmentSkyReflection=0\n"+
        "characterGlossyReflection=0\ncharacterDecalLayers=1\nmipBias=-0.5\nfog=1\n"+
        "borderless=1\ndof=0\nbloom=0\nfilm_grain=0\nlight_flares=0\nbrightness=0.50\n"+
        "crowd=0\ngrass=1\nshadows=0\nao=0\nantialiasing=0\npreset=0\n";

    static String resolution(String value) {
        switch (value) {
            case "960x540":
            case "1024x768":
            case "1280x720":
            case "1366x768":
            case "1920x1080":
                return value;
            default:
                return "1280x720";
        }
    }

    static String setValue(String text, String key, String value) {
        Pattern pattern = Pattern.compile("(?im)^([ \\t]*"+Pattern.quote(key)+"[ \\t]*=[ \\t]*)[^;\\r\\n]*");
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) return text + (text.endsWith("\n") ? "" : "\r\n") + key+"="+value+"\r\n";
        StringBuffer out = new StringBuffer();
        do {
            matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(1)+value+" "));
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    static String apply(Container container, String requested) throws IOException {
        String size = resolution(requested);
        String[] parts = size.split("x");
        File user = container.getUserDir();
        File documents = new File(user, "Documents");
        File legacy = new File(user, "My Documents");
        File modernIni = new File(documents, GAME);
        File legacyIni = new File(legacy, GAME);
        File config = modernIni.isFile() ? modernIni :
            legacyIni.isFile() ? legacyIni :
            documents.isDirectory() ? modernIni :
            legacy.isDirectory() ? legacyIni : modernIni;
        Path dest = config.toPath();
        Files.createDirectories(dest.getParent());
        boolean exists = Files.isRegularFile(dest);
        if (exists && Files.size(dest) > 131072) throw new IOException("Unexpected graphics config size");
        byte[] original = exists ? Files.readAllBytes(dest) : null;
        String text = original == null ? DEFAULT_INI : new String(original, StandardCharsets.UTF_8);
        String updated = setValue(setValue(setValue(text, "width", parts[0]), "height", parts[1]), "borderless", "1");
        if (!updated.equals(text) || !exists) {
            if (exists) {
                Path backup = dest.resolveSibling("config.ini.dbc14-display.bak");
                if (!Files.exists(backup)) Files.copy(dest, backup);
            }
            Path temp = Files.createTempFile(dest.getParent(), ".dbc14-display-", ".tmp");
            try {
                Files.write(temp, updated.getBytes(StandardCharsets.UTF_8));
                try { Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(temp, dest, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temp); }
        }
        return size+" / borderless ON / "+config.getAbsolutePath();
    }
}
