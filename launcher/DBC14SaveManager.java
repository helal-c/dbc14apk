package com.winlator;

import android.content.Context;
import android.net.Uri;
import com.winlator.container.Container;
import com.winlator.core.AppUtils;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Portable, save-only backups. Never writes game executables or texture assets. */
final class DBC14SaveManager {
    private static final long MAX = 1024L * 1024 * 1024;
    private static final String MARKER = "DBC14-SAVE-BACKUP.txt";

    private static boolean allowed(String n) {
        return n != null && n.matches("[A-Za-z0-9_ .-]{1,128}")
            && !n.startsWith(".")
            && (n.toLowerCase(Locale.ROOT).endsWith(".sav") || n.equalsIgnoreCase("config.ini"));
    }

    private static File target(File root, String n) throws IOException {
        if (!allowed(n)) throw new IOException("Unsupported save filename: " + n);
        File f = new File(root, n);
        if (Files.isSymbolicLink(f.toPath()) || !f.getCanonicalFile().getParentFile().equals(root.getCanonicalFile()))
            throw new IOException("Unsafe save destination: " + n);
        return f;
    }

    private static File[] saves(Container c) throws IOException {
        File root = DBC14PatchManager.profileDir(c);
        File[] files = root.listFiles(f -> f.isFile() && allowed(f.getName()) && !Files.isSymbolicLink(f.toPath()));
        if (files == null) return new File[0];
        Arrays.sort(files, Comparator.comparing(File::getName));
        if (files.length > 100) throw new IOException("Too many save files.");
        return files;
    }

    private static File folder() throws IOException {
        File d = new File(AppUtils.DIRECTORY_DOWNLOADS, "DBC14-SaveBackups");
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Cannot create Download/DBC14-SaveBackups");
        return d;
    }

    private static long transfer(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[65536];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > limit) throw new IOException("Save archive exceeds 1 GB.");
            out.write(buf, 0, n);
        }
        return total;
    }

    static synchronized String backup(Context context, Container c, boolean automatic) throws IOException {
        if (com.winlator.services.ForegroundService.isSessionActive())
            throw new IOException("Close the game completely before backing up.");
        File[] files = saves(c);
        if (files.length == 0) return "No save files found yet.";
        boolean hasSave = false;
        for (File f : files) hasSave |= f.getName().toLowerCase(Locale.ROOT).endsWith(".sav");
        if (!hasSave) return "No career/profile saves found yet.";
        String date = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        String prefix = (automatic ? "auto-" : "manual-") + c.id + "-" + date + "-";
        File dir = folder();
        if (automatic) {
            File[] today = dir.listFiles(f -> f.isFile() && f.getName().startsWith(prefix) && f.getName().endsWith(".zip"));
            if (today != null && today.length > 0) return "Daily pre-launch backup already exists: " + today[0].getName();
        }
        File dest = new File(dir, prefix + UUID.randomUUID().toString().substring(0,8) + ".zip");
        File tmp = File.createTempFile(".dbc14-", ".tmp", dir);
        long total = 0;
        try {
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                zip.putNextEntry(new ZipEntry(MARKER));
                zip.write("DBC14 save archive v1\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
                for (File f : files) {
                    zip.putNextEntry(new ZipEntry(f.getName()));
                    try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
                        total += transfer(in, zip, MAX - total);
                    }
                    zip.closeEntry();
                }
            }
            Files.move(tmp.toPath(), dest.toPath());
        } finally { Files.deleteIfExists(tmp.toPath()); }
        return "Saved " + files.length + " files: " + dest.getAbsolutePath();
    }

    private static void atomicCopy(File src, File dest) throws IOException {
        Path temp = Files.createTempFile(dest.getParentFile().toPath(), ".dbc14-save-", ".tmp");
        try {
            Files.copy(src.toPath(), temp, StandardCopyOption.REPLACE_EXISTING);
            try { Files.move(temp, dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, dest.toPath(), StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }

    static synchronized String restore(Context context, Container c, Uri uri) throws IOException {
        if (com.winlator.services.ForegroundService.isSessionActive())
            throw new IOException("Close the game completely before restoring.");
        File stage = Files.createTempDirectory(context.getCacheDir().toPath(), "dbc14-save-").toFile();
        File incoming = new File(stage, "incoming"), prior = new File(stage, "prior");
        if (!incoming.mkdir() || !prior.mkdir()) throw new IOException("Cannot prepare restore.");
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        ArrayList<String> applied = new ArrayList<>();
        boolean marker = false, keepStage = false;
        long total = 0;
        File root = DBC14PatchManager.profileDir(c);
        try {
            InputStream raw = context.getContentResolver().openInputStream(uri);
            if (raw == null) throw new IOException("Cannot read backup ZIP.");
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw))) {
                ZipEntry e;
                int count = 0;
                while ((e = zip.getNextEntry()) != null) {
                    if (++count > 101 || e.isDirectory()) throw new IOException("Invalid backup structure.");
                    String n = e.getName();
                    if (n.equals(MARKER)) {
                        if (marker) throw new IOException("Duplicate manifest.");
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        transfer(zip, b, 256);
                        if (!b.toString("UTF-8").equals("DBC14 save archive v1\n")) throw new IOException("Invalid backup marker.");
                        marker = true;
                    } else {
                        if (!allowed(n) || !names.add(n)) throw new IOException("Unsafe/duplicate save entry: " + n);
                        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target(incoming,n)))) {
                            total += transfer(zip, out, MAX - total);
                        }
                    }
                    zip.closeEntry();
                }
            }
            if (!marker || names.isEmpty()) throw new IOException("Select a ZIP created by DBC14 Save Manager.");
            if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create game save directory.");
            String pre = backup(context, c, false);
            // Copy originals for rollback before modifying anything. Extra current saves are retained.
            for (String n : names) {
                File d = target(root,n);
                if (d.exists()) {
                    if (!d.isFile()) throw new IOException("Invalid destination: " + n);
                    Files.copy(d.toPath(), target(prior,n).toPath());
                }
            }
            try {
                for (String n : names) {
                    atomicCopy(target(incoming,n), target(root,n));
                    applied.add(n);
                }
            } catch (IOException | RuntimeException error) {
                try {
                    for (String n : applied) {
                        File old = target(prior,n), d = target(root,n);
                        if (old.isFile()) atomicCopy(old,d); else Files.deleteIfExists(d.toPath());
                    }
                } catch (Exception rollback) {
                    keepStage = true;
                    throw new IOException("Restore interrupted; recovery files retained at " + stage + ". " + pre, error);
                }
                throw new IOException("Restore reverted: " + error.getMessage(), error);
            }
            return "Restored " + names.size() + " files. Other saves retained.\nPrevious saves: " + pre;
        } finally {
            if (!keepStage) {
                for (File d : new File[]{incoming,prior}) {
                    File[] children = d.listFiles();
                    if (children != null) for (File f : children) f.delete();
                    d.delete();
                }
                stage.delete();
            }
        }
    }
}
