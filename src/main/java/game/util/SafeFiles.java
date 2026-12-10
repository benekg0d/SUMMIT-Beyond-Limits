package game.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/** Bezpieczne operacje na plikach: zapis atomowy, odczyt z limitem, ochrona przed wyjsciem poza katalog i symlinkami. */
public final class SafeFiles {
    private SafeFiles() {}

    /** Zapis atomowy: plik tymczasowy w tym samym katalogu + fsync + przeniesienie (ATOMIC_MOVE, gdy mozliwe). */
    public static void atomicWrite(Path target, byte[] data) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = dir.resolve(target.getFileName() + ".tmp");
        try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ch.write(java.nio.ByteBuffer.wrap(data));
            ch.force(true);
        }
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void atomicWriteString(Path target, String text) throws IOException {
        atomicWrite(target, text.getBytes(StandardCharsets.UTF_8));
    }

    /** Czyta plik, odmawiajac gdy jest wiekszy niz {@code maxBytes}. */
    public static byte[] readLimited(Path p, long maxBytes) throws IOException {
        if (!Files.isRegularFile(p)) throw new IOException("To nie jest zwykly plik: " + p);
        long size = Files.size(p);
        if (size > maxBytes) throw new IOException("Plik za duzy (" + size + " B, limit " + maxBytes + " B): " + p);
        try (InputStream in = Files.newInputStream(p)) {
            byte[] b = in.readNBytes((int) maxBytes + 1);
            if (b.length > maxBytes) throw new IOException("Plik za duzy: " + p);
            return b;
        }
    }

    public static String readString(Path p, long maxBytes) throws IOException {
        return new String(readLimited(p, maxBytes), StandardCharsets.UTF_8);
    }

    /** True, gdy {@code p} (po rozwiazaniu) lezy wewnatrz {@code base}. */
    public static boolean isInside(Path base, Path p) {
        try {
            Path b = base.toRealPath();
            Path r = p.toAbsolutePath().normalize();
            Path real = Files.exists(p) ? p.toRealPath() : r;
            return real.startsWith(b) && r.startsWith(b);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Rozwiazuje sciezke wzgledna wewnatrz katalogu bazowego. Zwraca null, gdy sciezka ucieka poza katalog
     * (".."), jest bezwzgledna, albo ktorykolwiek jej element jest dowiazaniem symbolicznym.
     */
    public static Path resolveSafe(Path base, String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.startsWith("\\") || rel.contains("..") || rel.indexOf(':') >= 0 || rel.indexOf('\0') >= 0) return null;
        Path b = base.toAbsolutePath().normalize();
        Path p = b.resolve(rel).normalize();
        if (!p.startsWith(b)) return null;
        Path cur = b;
        for (Path part : b.relativize(p)) {
            cur = cur.resolve(part);
            if (Files.isSymbolicLink(cur)) return null;
        }
        return p;
    }

    public static boolean isSymlink(Path p) { return Files.isSymbolicLink(p); }

    /** Lista podkatalogow (bez dowiazan symbolicznych), posortowana alfabetycznie. */
    public static List<Path> subdirs(Path dir) {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return out;
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(x -> Files.isDirectory(x, LinkOption.NOFOLLOW_LINKS)).forEach(out::add);
        } catch (IOException ignored) { }
        Collections.sort(out);
        return out;
    }

    /** Rekurencyjna lista plikow o danym rozszerzeniu (bez dowiazan symbolicznych, limit {@code max}). */
    public static List<Path> files(Path dir, String ext, int max) {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return out;
        try (Stream<Path> s = Files.walk(dir, 8)) {
            s.filter(x -> Files.isRegularFile(x, LinkOption.NOFOLLOW_LINKS) && x.getFileName().toString().toLowerCase().endsWith(ext))
                    .sorted().limit(max).forEach(out::add);
        } catch (IOException ignored) { }
        return out;
    }

    public static void deleteRecursive(Path dir) throws IOException {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (Stream<Path> s = Files.walk(dir)) {
            List<Path> all = new ArrayList<>();
            s.forEach(all::add);
            Collections.sort(all, Collections.reverseOrder());
            for (Path p : all) Files.delete(p);
        }
    }

    public static void copyRecursive(Path src, Path dst) throws IOException {
        try (Stream<Path> s = Files.walk(src)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                Path t = dst.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else { Files.createDirectories(t.getParent()); Files.copy(p, t, StandardCopyOption.REPLACE_EXISTING); }
            }
        }
    }

    public static String sha256(byte[] data) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
