package com.termux.x11;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Byte-for-byte compatible Java implementation of cryptdir.ts (ZCRYPT v1, AES-256-GCM + scrypt N=16384 r=8 p=1).
 */
final class Zcrypt {
    private static final byte[] MAGIC = "ZCRYPT".getBytes(StandardCharsets.US_ASCII);
    private static final byte VERSION = 1;
    private static final int HEADER_LEN = 49; // 6 + 1 + 16 + 12 + 12 + 2
    private static final int SCRYPT_N = 16384;
    private static final int SCRYPT_R = 8;
    private static final int SCRYPT_P = 1;
    private static final SecureRandom RNG = new SecureRandom();

    private static final Set<String> ENCRYPTED_EXTS = new HashSet<>(Arrays.asList(
            ".enc", ".crypt", ".encrypted", ".aes", ".gpg", ".pgp", ".age", ".sealed", ".kdbx", ".enc2", ".tc"
    ));

    static boolean isZcryptFile(File f) {
        if (f == null || !f.isFile() || f.length() < HEADER_LEN + 16) return false;
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] hdr = new byte[6];
            return fis.read(hdr) == 6 && Arrays.equals(hdr, MAGIC);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isAlreadyEncrypted(File f) {
        String name = f.getName().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && ENCRYPTED_EXTS.contains(name.substring(dot))) return true;
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[24];
            int n = fis.read(buf);
            if (n < 4) return false;
            if (n >= 6 && startsWith(buf, MAGIC)) return true;
            if (n >= 8 && startsWith(buf, "Salted__".getBytes(StandardCharsets.US_ASCII))) return true;
            if (n >= 19 && startsWith(buf, "age-encryption.org/".getBytes(StandardCharsets.US_ASCII))) return true;
            if (n >= 15 && startsWith(buf, "-----BEGIN PGP ".getBytes(StandardCharsets.US_ASCII))) return true;
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean startsWith(byte[] buf, byte[] prefix) {
        if (buf.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (buf[i] != prefix[i]) return false;
        }
        return true;
    }

    static JSONObject encryptPaths(JSONArray paths, String password) throws Exception {
        if (password == null || password.isEmpty()) throw new IllegalArgumentException("Password required");
        List<File> targets = new ArrayList<>();
        int skipped = 0;
        for (int i = 0; i < paths.length(); i++) {
            File f = new File(paths.getString(i));
            skipped += collectForEncrypt(f, targets);
        }
        if (targets.isEmpty()) {
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("count", 0);
            out.put("skipped", skipped);
            out.put("bytes", 0L);
            return out;
        }
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        byte[] key = scrypt(password.getBytes(StandardCharsets.UTF_8), salt, SCRYPT_N, SCRYPT_R, SCRYPT_P, 32);

        int count = 0;
        long totalBytes = 0;
        JSONArray errors = new JSONArray();
        for (File f : targets) {
            try {
                totalBytes += encryptSingle(f, key, salt);
                count++;
            } catch (Throwable t) {
                errors.put(f.getName() + ": " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()));
            }
        }
        JSONObject out = new JSONObject();
        out.put("ok", errors.length() == 0 || count > 0);
        out.put("count", count);
        out.put("skipped", skipped);
        out.put("bytes", totalBytes);
        out.put("errors", errors);
        return out;
    }

    static JSONObject decryptPaths(JSONArray paths, String password) throws Exception {
        if (password == null || password.isEmpty()) throw new IllegalArgumentException("Password required");
        List<File> targets = new ArrayList<>();
        for (int i = 0; i < paths.length(); i++) {
            collectForDecrypt(new File(paths.getString(i)), targets);
        }
        Map<String, byte[]> keyCache = new HashMap<>();
        int count = 0;
        long totalBytes = 0;
        JSONArray errors = new JSONArray();
        JSONArray outputPaths = new JSONArray();
        for (File f : targets) {
            try {
                File[] outFile = new File[1];
                totalBytes += decryptSingle(f, password, keyCache, outFile);
                if (outFile[0] != null) outputPaths.put(outFile[0].getAbsolutePath());
                count++;
            } catch (Throwable t) {
                errors.put(f.getName() + ": " + (t.getMessage() != null ? t.getMessage() : "Wrong password or corrupted"));
            }
        }
        JSONObject out = new JSONObject();
        out.put("ok", count > 0 || (targets.isEmpty() && errors.length() == 0));
        if (count == 0 && errors.length() > 0) {
            out.put("error", errors.getString(0));
        }
        out.put("count", count);
        out.put("bytes", totalBytes);
        out.put("errors", errors);
        out.put("outputPaths", outputPaths);
        return out;
    }

    private static File getPeekDir() {
        String tmp = System.getenv("TMPDIR");
        if (tmp == null || tmp.isEmpty()) tmp = "/data/data/com.termux/files/usr/tmp";
        File dir = new File(tmp, ".gemux_peek");
        if (!dir.exists()) {
            dir.mkdirs();
            dir.setReadable(true, true);
            dir.setWritable(true, true);
            dir.setExecutable(true, true);
        }
        return dir;
    }

    static JSONObject peekFile(String srcPath, String password) throws Exception {
        if (srcPath == null || srcPath.isEmpty()) throw new IllegalArgumentException("Path required");
        if (password == null || password.isEmpty()) throw new IllegalArgumentException("Password required");
        File src = new File(srcPath);
        if (!src.isFile()) throw new Exception("File not found");
        long fileSize = src.length();
        if (fileSize < HEADER_LEN + 16) throw new Exception("Not a valid ZCRYPT file");

        byte[] header = new byte[HEADER_LEN];
        byte[] encFn;
        int headerEnd;
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            raf.readFully(header);
            if (!startsWith(header, MAGIC)) throw new Exception("Invalid ZCRYPT header");
            if (header[6] != VERSION) throw new Exception("Unsupported ZCRYPT version");
            int fnLen = ((header[47] & 0xFF) << 8) | (header[48] & 0xFF);
            encFn = new byte[fnLen];
            raf.readFully(encFn);
            headerEnd = HEADER_LEN + fnLen;
        }

        byte[] salt = Arrays.copyOfRange(header, 7, 23);
        byte[] fileNonce = Arrays.copyOfRange(header, 23, 35);
        byte[] fnNonce = Arrays.copyOfRange(header, 35, 47);

        byte[] key = scrypt(password.getBytes(StandardCharsets.UTF_8), salt, SCRYPT_N, SCRYPT_R, SCRYPT_P, 32);
        SecretKeySpec keySpec = new SecretKeySpec(key, "AES");

        Cipher fnDec = Cipher.getInstance("AES/GCM/NoPadding");
        fnDec.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, fnNonce));
        fnDec.updateAAD(MAGIC);
        String origName = new String(fnDec.doFinal(encFn), StandardCharsets.UTF_8);

        String ext = "";
        int dot = origName.lastIndexOf('.');
        if (dot > 0 && dot < origName.length() - 1) {
            String candidate = origName.substring(dot);
            if (candidate.length() <= 12 && !candidate.contains("/") && !candidate.contains("\\")) {
                ext = candidate;
            }
        }
        byte[] rand = new byte[12];
        RNG.nextBytes(rand);
        File peekDir = getPeekDir();
        File dest = new File(peekDir, "peek_" + toHex(rand) + ext);

        Cipher fileDec = Cipher.getInstance("AES/GCM/NoPadding");
        fileDec.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, fileNonce));
        byte[] aad = new byte[6 + 1 + 16 + 12];
        System.arraycopy(MAGIC, 0, aad, 0, 6);
        aad[6] = VERSION;
        System.arraycopy(salt, 0, aad, 7, 16);
        System.arraycopy(fileNonce, 0, aad, 23, 12);
        fileDec.updateAAD(aad);

        long totalBytes = 0;
        try (FileInputStream fis = new FileInputStream(src);
             FileOutputStream fos = new FileOutputStream(dest)) {
            long skipped = 0;
            while (skipped < headerEnd) {
                long s = fis.skip(headerEnd - skipped);
                if (s <= 0) break;
                skipped += s;
            }
            byte[] buf = new byte[65536];
            int n;
            while ((n = fis.read(buf)) > 0) {
                byte[] dec = fileDec.update(buf, 0, n);
                if (dec != null && dec.length > 0) {
                    fos.write(dec);
                    totalBytes += dec.length;
                }
            }
            byte[] tail = fileDec.doFinal();
            if (tail != null && tail.length > 0) {
                fos.write(tail);
                totalBytes += tail.length;
            }
        } catch (Throwable t) {
            dest.delete();
            throw t;
        } finally {
            Arrays.fill(key, (byte) 0);
        }

        dest.setReadable(true, true);
        dest.setWritable(true, true);

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("peekPath", dest.getAbsolutePath());
        out.put("originalName", origName);
        out.put("size", totalBytes);
        return out;
    }

    static JSONObject wipePeek(String peekPath) throws Exception {
        File peekDir = getPeekDir();
        String dirCanon = peekDir.getCanonicalPath();
        int wiped = 0;
        if (peekPath != null && !peekPath.isEmpty()) {
            File target = new File(peekPath);
            if (target.exists() && target.getCanonicalPath().startsWith(dirCanon + File.separator)) {
                if (target.delete()) wiped++;
            }
        } else {
            File[] kids = peekDir.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    if (k.isFile() && k.delete()) wiped++;
                }
            }
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("wiped", wiped);
        return out;
    }

    private static int collectForEncrypt(File f, List<File> out) {
        if (!f.exists()) return 0;
        try { if (Files.isSymbolicLink(f.toPath())) return 0; } catch (Throwable ignored) {}
        String name = f.getName();
        if (name.equals(".git") || name.endsWith(".tmp")) return 0;
        if (f.isDirectory()) {
            int skipped = 0;
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) skipped += collectForEncrypt(k, out);
            }
            return skipped;
        } else if (f.isFile()) {
            if (isAlreadyEncrypted(f)) return 1;
            out.add(f);
        }
        return 0;
    }

    private static void collectForDecrypt(File f, List<File> out) {
        if (!f.exists()) return;
        try { if (Files.isSymbolicLink(f.toPath())) return; } catch (Throwable ignored) {}
        String name = f.getName();
        if (name.equals(".git") || name.endsWith(".tmp")) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) collectForDecrypt(k, out);
            }
        } else if (f.isFile() && isZcryptFile(f)) {
            out.add(f);
        }
    }

    private static long encryptSingle(File src, byte[] key, byte[] salt) throws Exception {
        File dir = src.getParentFile();
        String basename = src.getName();
        byte[] randName = new byte[16];
        RNG.nextBytes(randName);
        String encName = toHex(randName);
        File dest = new File(dir, encName);
        File tmp = new File(dir, encName + ".tmp." + android.os.Process.myPid());

        SecretKeySpec keySpec = new SecretKeySpec(key, "AES");

        byte[] fnNonce = new byte[12];
        RNG.nextBytes(fnNonce);
        Cipher fnCipher = Cipher.getInstance("AES/GCM/NoPadding");
        fnCipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(128, fnNonce));
        fnCipher.updateAAD(MAGIC);
        byte[] encFn = fnCipher.doFinal(basename.getBytes(StandardCharsets.UTF_8));

        byte[] fileNonce = new byte[12];
        RNG.nextBytes(fileNonce);
        Cipher fileCipher = Cipher.getInstance("AES/GCM/NoPadding");
        fileCipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(128, fileNonce));
        byte[] aad = new byte[6 + 1 + 16 + 12];
        System.arraycopy(MAGIC, 0, aad, 0, 6);
        aad[6] = VERSION;
        System.arraycopy(salt, 0, aad, 7, 16);
        System.arraycopy(fileNonce, 0, aad, 23, 12);
        fileCipher.updateAAD(aad);

        byte[] header = new byte[HEADER_LEN];
        System.arraycopy(MAGIC, 0, header, 0, 6);
        header[6] = VERSION;
        System.arraycopy(salt, 0, header, 7, 16);
        System.arraycopy(fileNonce, 0, header, 23, 12);
        System.arraycopy(fnNonce, 0, header, 35, 12);
        header[47] = (byte) ((encFn.length >>> 8) & 0xFF);
        header[48] = (byte) (encFn.length & 0xFF);

        long totalBytes = 0;
        try (FileInputStream fis = new FileInputStream(src);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(header);
            fos.write(encFn);
            byte[] buf = new byte[65536];
            int n;
            while ((n = fis.read(buf)) > 0) {
                totalBytes += n;
                byte[] outChunk = fileCipher.update(buf, 0, n);
                if (outChunk != null && outChunk.length > 0) fos.write(outChunk);
            }
            byte[] tail = fileCipher.doFinal();
            if (tail != null && tail.length > 0) fos.write(tail);
        } catch (Throwable t) {
            tmp.delete();
            throw t;
        }

        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new Exception("Rename failed");
        }
        src.delete();
        return totalBytes;
    }

    private static long decryptSingle(File src, String password, Map<String, byte[]> keyCache, File[] outFile) throws Exception {
        long fileSize = src.length();
        if (fileSize < HEADER_LEN + 16) throw new Exception("File too small");

        byte[] header = new byte[HEADER_LEN];
        byte[] encFn;
        int headerEnd;
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            raf.readFully(header);
            if (!startsWith(header, MAGIC)) throw new Exception("Invalid ZCRYPT header");
            if (header[6] != VERSION) throw new Exception("Unsupported ZCRYPT version");
            int fnLen = ((header[47] & 0xFF) << 8) | (header[48] & 0xFF);
            encFn = new byte[fnLen];
            raf.readFully(encFn);
            headerEnd = HEADER_LEN + fnLen;
        }

        byte[] salt = Arrays.copyOfRange(header, 7, 23);
        byte[] fileNonce = Arrays.copyOfRange(header, 23, 35);
        byte[] fnNonce = Arrays.copyOfRange(header, 35, 47);

        String saltHex = toHex(salt);
        byte[] key = keyCache.get(saltHex);
        if (key == null) {
            key = scrypt(password.getBytes(StandardCharsets.UTF_8), salt, SCRYPT_N, SCRYPT_R, SCRYPT_P, 32);
            keyCache.put(saltHex, key);
        }
        SecretKeySpec keySpec = new SecretKeySpec(key, "AES");

        Cipher fnDec = Cipher.getInstance("AES/GCM/NoPadding");
        fnDec.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, fnNonce));
        fnDec.updateAAD(MAGIC);
        String origName = new String(fnDec.doFinal(encFn), StandardCharsets.UTF_8);

        File dir = src.getParentFile();
        File dest = new File(dir, origName);
        File tmp = new File(dir, origName + ".tmp." + android.os.Process.myPid());

        Cipher fileDec = Cipher.getInstance("AES/GCM/NoPadding");
        fileDec.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, fileNonce));
        byte[] aad = new byte[6 + 1 + 16 + 12];
        System.arraycopy(MAGIC, 0, aad, 0, 6);
        aad[6] = VERSION;
        System.arraycopy(salt, 0, aad, 7, 16);
        System.arraycopy(fileNonce, 0, aad, 23, 12);
        fileDec.updateAAD(aad);

        long totalBytes = 0;
        try (FileInputStream fis = new FileInputStream(src);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            long skipped = 0;
            while (skipped < headerEnd) {
                long s = fis.skip(headerEnd - skipped);
                if (s <= 0) break;
                skipped += s;
            }
            byte[] buf = new byte[65536];
            int n;
            while ((n = fis.read(buf)) > 0) {
                byte[] dec = fileDec.update(buf, 0, n);
                if (dec != null && dec.length > 0) {
                    fos.write(dec);
                    totalBytes += dec.length;
                }
            }
            byte[] tail = fileDec.doFinal();
            if (tail != null && tail.length > 0) {
                fos.write(tail);
                totalBytes += tail.length;
            }
        } catch (Throwable t) {
            tmp.delete();
            throw t;
        }

        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new Exception("Rename failed");
        }
        src.delete();
        if (outFile != null && outFile.length > 0) outFile[0] = dest;
        return totalBytes;
    }

    private static String toHex(byte[] b) {
        char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 0xFF;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0F];
        }
        return new String(out);
    }

    // ---- Pure-Java RFC 7914 scrypt (N=16384, r=8, p=1) ----

    private static byte[] scrypt(byte[] pass, byte[] salt, int N, int r, int p, int dkLen) throws Exception {
        int blockSize = 128 * r;
        byte[] B = pbkdf2HmacSha256(pass, salt, 1, p * blockSize);
        byte[] XY = new byte[2 * blockSize];
        byte[] V = new byte[blockSize * N];
        for (int i = 0; i < p; i++) {
            smix(B, i * blockSize, r, N, V, XY);
        }
        return pbkdf2HmacSha256(pass, B, 1, dkLen);
    }

    private static byte[] pbkdf2HmacSha256(byte[] pass, byte[] salt, int iterations, int dkLen) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(pass, "HmacSHA256"));
        int hLen = 32;
        int blocks = (dkLen + hLen - 1) / hLen;
        byte[] out = new byte[blocks * hLen];
        byte[] intBuf = new byte[4];
        for (int i = 1; i <= blocks; i++) {
            intBuf[0] = (byte) (i >>> 24);
            intBuf[1] = (byte) (i >>> 16);
            intBuf[2] = (byte) (i >>> 8);
            intBuf[3] = (byte) i;
            mac.update(salt);
            mac.update(intBuf);
            byte[] u = mac.doFinal();
            byte[] t = Arrays.copyOf(u, hLen);
            for (int c = 1; c < iterations; c++) {
                u = mac.doFinal(u);
                for (int j = 0; j < hLen; j++) t[j] ^= u[j];
            }
            System.arraycopy(t, 0, out, (i - 1) * hLen, hLen);
        }
        return Arrays.copyOf(out, dkLen);
    }

    private static void smix(byte[] B, int Bi, int r, int N, byte[] V, byte[] XY) {
        int blockSize = 128 * r;
        System.arraycopy(B, Bi, XY, 0, blockSize);
        for (int i = 0; i < N; i++) {
            System.arraycopy(XY, 0, V, i * blockSize, blockSize);
            blockMixSalsa8(XY, blockSize, r);
        }
        for (int i = 0; i < N; i++) {
            int j = integerify(XY, r) & (N - 1);
            xor(XY, 0, V, j * blockSize, blockSize);
            blockMixSalsa8(XY, blockSize, r);
        }
        System.arraycopy(XY, 0, B, Bi, blockSize);
    }

    private static int integerify(byte[] B, int r) {
        int off = (2 * r - 1) * 64;
        return (B[off] & 0xFF) | ((B[off + 1] & 0xFF) << 8) | ((B[off + 2] & 0xFF) << 16) | ((B[off + 3] & 0xFF) << 24);
    }

    private static void xor(byte[] dst, int dOff, byte[] src, int sOff, int len) {
        for (int i = 0; i < len; i++) dst[dOff + i] ^= src[sOff + i];
    }

    private static void blockMixSalsa8(byte[] BY, int Yi, int r) {
        byte[] X = new byte[64];
        System.arraycopy(BY, (2 * r - 1) * 64, X, 0, 64);
        for (int i = 0; i < 2 * r; i++) {
            xor(X, 0, BY, i * 64, 64);
            salsa20_8(X);
            System.arraycopy(X, 0, BY, Yi + i * 64, 64);
        }
        for (int i = 0; i < r; i++) {
            System.arraycopy(BY, Yi + (i * 2) * 64, BY, i * 64, 64);
        }
        for (int i = 0; i < r; i++) {
            System.arraycopy(BY, Yi + (i * 2 + 1) * 64, BY, (i + r) * 64, 64);
        }
    }

    private static void salsa20_8(byte[] B) {
        int[] B32 = new int[16];
        int[] x = new int[16];
        for (int i = 0; i < 16; i++) {
            int o = i * 4;
            B32[i] = (B[o] & 0xFF) | ((B[o + 1] & 0xFF) << 8) | ((B[o + 2] & 0xFF) << 16) | ((B[o + 3] & 0xFF) << 24);
            x[i] = B32[i];
        }
        for (int i = 8; i > 0; i -= 2) {
            x[ 4] ^= Integer.rotateLeft(x[ 0] + x[12],  7);
            x[ 8] ^= Integer.rotateLeft(x[ 4] + x[ 0],  9);
            x[12] ^= Integer.rotateLeft(x[ 8] + x[ 4], 13);
            x[ 0] ^= Integer.rotateLeft(x[12] + x[ 8], 18);
            x[ 9] ^= Integer.rotateLeft(x[ 5] + x[ 1],  7);
            x[13] ^= Integer.rotateLeft(x[ 9] + x[ 5],  9);
            x[ 1] ^= Integer.rotateLeft(x[13] + x[ 9], 13);
            x[ 5] ^= Integer.rotateLeft(x[ 1] + x[13], 18);
            x[14] ^= Integer.rotateLeft(x[10] + x[ 6],  7);
            x[ 2] ^= Integer.rotateLeft(x[14] + x[10],  9);
            x[ 6] ^= Integer.rotateLeft(x[ 2] + x[14], 13);
            x[10] ^= Integer.rotateLeft(x[ 6] + x[ 2], 18);
            x[ 3] ^= Integer.rotateLeft(x[15] + x[11],  7);
            x[ 7] ^= Integer.rotateLeft(x[ 3] + x[15],  9);
            x[11] ^= Integer.rotateLeft(x[ 7] + x[ 3], 13);
            x[15] ^= Integer.rotateLeft(x[11] + x[ 7], 18);

            x[ 1] ^= Integer.rotateLeft(x[ 0] + x[ 3],  7);
            x[ 2] ^= Integer.rotateLeft(x[ 1] + x[ 0],  9);
            x[ 3] ^= Integer.rotateLeft(x[ 2] + x[ 1], 13);
            x[ 0] ^= Integer.rotateLeft(x[ 3] + x[ 2], 18);
            x[ 6] ^= Integer.rotateLeft(x[ 5] + x[ 4],  7);
            x[ 7] ^= Integer.rotateLeft(x[ 6] + x[ 5],  9);
            x[ 4] ^= Integer.rotateLeft(x[ 7] + x[ 6], 13);
            x[ 5] ^= Integer.rotateLeft(x[ 4] + x[ 7], 18);
            x[11] ^= Integer.rotateLeft(x[10] + x[ 9],  7);
            x[ 8] ^= Integer.rotateLeft(x[11] + x[10],  9);
            x[ 9] ^= Integer.rotateLeft(x[ 8] + x[11], 13);
            x[10] ^= Integer.rotateLeft(x[ 9] + x[ 8], 18);
            x[12] ^= Integer.rotateLeft(x[15] + x[14],  7);
            x[13] ^= Integer.rotateLeft(x[12] + x[15],  9);
            x[14] ^= Integer.rotateLeft(x[13] + x[12], 13);
            x[15] ^= Integer.rotateLeft(x[14] + x[13], 18);
        }
        for (int i = 0; i < 16; i++) {
            int v = B32[i] + x[i];
            int o = i * 4;
            B[o] = (byte) v;
            B[o + 1] = (byte) (v >>> 8);
            B[o + 2] = (byte) (v >>> 16);
            B[o + 3] = (byte) (v >>> 24);
        }
    }
}
