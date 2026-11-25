package com.opeshealth.patient_engagement.application.messaging;

import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Validates and cleans a Health Chat file (same approach as the workforce staff-photo pipeline, PhotoSanitizer):
 * <ul>
 * <li>Images: JPEG or PNG only, magic bytes must match the declared type; dimensions read from the header BEFORE decoding and capped ({@link #MAX_SIDE} per side,
 *     {@link #MAX_PIXELS} in total) against decompression bombs; the pixels are re-encoded into a fresh file, which drops every metadata block (EXIF incl. GPS,
 *     XMP, comments). The EXIF orientation is applied to the pixels first so a phone photo is not shown sideways. Larger than {@link #STORE_SIDE} per side is
 *     scaled down. HEIC/HEIF is refused with a clear message (the server cannot decode it; the app converts photos to JPEG before upload).</li>
 * <li>PDF: magic bytes {@code %PDF-} and the size cap only (no active-content inspection beyond the type, by decision); stored byte for byte and always served
 *     with nosniff and an explicit content type.</li>
 * </ul>
 * A JPEG thumbnail ({@link #THUMB_SIDE} px longest side) is produced for images.
 */
public final class ChatFileSanitizer {
    public static final int MAX_SIDE = 8192;
    public static final long MAX_PIXELS = 40_000_000L;
    public static final int STORE_SIDE = 4096;
    public static final int THUMB_SIDE = 320;
    public static final String JPEG = "image/jpeg", PNG = "image/png", PDF = "application/pdf";

    public record Clean(String kind, String contentType, byte[] bytes, Integer width, Integer height, byte[] thumbnail) {}

    public static class Rejected extends RuntimeException {
        private final String code;
        public Rejected(String code, String m) { super(m); this.code = code; }
        /** Machine code for the app: type | size | unreadable | heic | dimensions. */
        public String code() { return code; }
    }

    private ChatFileSanitizer() {}

    public static String normalizeType(String declared) {
        return declared == null ? "" : declared.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isHeic(byte[] in) {
        if (in == null || in.length < 12) return false;
        if (!(in[4] == 'f' && in[5] == 't' && in[6] == 'y' && in[7] == 'p')) return false;
        String brand = new String(in, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
        return brand.startsWith("hei") || brand.startsWith("hev") || brand.equals("mif1") || brand.equals("msf1") || brand.equals("avif");
    }

    static boolean isJpeg(byte[] in) { return in.length > 3 && (in[0] & 0xff) == 0xff && (in[1] & 0xff) == 0xd8 && (in[2] & 0xff) == 0xff; }
    static boolean isPng(byte[] in) {
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
        if (in.length < 8) return false;
        for (int i = 0; i < 8; i++) if (in[i] != sig[i]) return false;
        return true;
    }
    static boolean isPdf(byte[] in) { return in.length > 5 && in[0] == '%' && in[1] == 'P' && in[2] == 'D' && in[3] == 'F' && in[4] == '-'; }

    /**
     * @param maxBytes the tenant's size cap (already bounded by the service)
     * @param imagesAllowed / documentsAllowed the tenant's type policy
     */
    public static Clean sanitize(String declaredType, byte[] in, int maxBytes, boolean imagesAllowed, boolean documentsAllowed) {
        if (in == null || in.length == 0) throw new Rejected("size", "the file is empty");
        if (in.length > maxBytes) throw new Rejected("size", "the file is larger than the limit of " + mb(maxBytes));
        String type = normalizeType(declaredType);
        if (isHeic(in) || type.equals("image/heic") || type.equals("image/heif")) throw new Rejected("heic", "HEIC/HEIF photos are not accepted: send a JPEG or PNG (the app converts photos automatically)");
        switch (type) {
            case JPEG, PNG -> {
                if (!imagesAllowed) throw new Rejected("type", "images are not allowed by this organisation's policy");
                if (type.equals(JPEG) ? !isJpeg(in) : !isPng(in)) throw new Rejected("type", "the file content does not match " + type);
                return image(type, in, maxBytes);
            }
            case PDF -> {
                if (!documentsAllowed) throw new Rejected("type", "documents are not allowed by this organisation's policy");
                if (!isPdf(in)) throw new Rejected("type", "the file is not a PDF document");
                return new Clean("document", PDF, in, null, null, null);
            }
            default -> throw new Rejected("type", "only JPEG or PNG images and PDF documents are accepted");
        }
    }

    private static Clean image(String type, byte[] in, int maxBytes) {
        BufferedImage img;
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(in))) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(iis);
            if (!it.hasNext()) throw new Rejected("unreadable", "the image cannot be read");
            ImageReader r = it.next();
            try {
                r.setInput(iis, true, true);
                int w = r.getWidth(0), h = r.getHeight(0);
                if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE || (long) w * h > MAX_PIXELS)
                    throw new Rejected("dimensions", "the image is larger than " + MAX_SIDE + " pixels per side or " + (MAX_PIXELS / 1_000_000) + " megapixels");
                img = r.read(0);
            } finally { r.dispose(); }
        } catch (IOException | RuntimeException e) {
            if (e instanceof Rejected x) throw x;
            throw new Rejected("unreadable", "the image cannot be read");
        }
        boolean png = type.equals(PNG);
        if (!png) img = orient(img, exifOrientation(in));
        BufferedImage stored = draw(img, scale(img.getWidth(), img.getHeight(), STORE_SIDE), png);
        byte[] clean = encode(stored, png);
        if (clean.length > maxBytes) throw new Rejected("size", "the image is larger than the limit of " + mb(maxBytes) + " after processing");
        byte[] thumb = encode(draw(stored, scale(stored.getWidth(), stored.getHeight(), THUMB_SIDE), false), false);
        return new Clean("image", type, clean, stored.getWidth(), stored.getHeight(), thumb);
    }

    private static double scale(int w, int h, int side) { return Math.min(1.0, side / (double) Math.max(w, h)); }

    private static BufferedImage draw(BufferedImage src, double f, boolean alpha) {
        int w = Math.max(1, (int) Math.round(src.getWidth() * f)), h = Math.max(1, (int) Math.round(src.getHeight() * f));
        BufferedImage out = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            if (!alpha) { g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, w, h); }
            g.drawImage(src, 0, 0, w, h, null);
        } finally { g.dispose(); }
        return out;
    }

    private static byte[] encode(BufferedImage img, boolean png) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            if (png) {
                if (!ImageIO.write(img, "png", bos)) throw new Rejected("unreadable", "the image cannot be encoded");
            } else {
                ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
                try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bos)) {
                    w.setOutput(out);
                    ImageWriteParam p = w.getDefaultWriteParam();
                    p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    p.setCompressionQuality(0.85f);
                    w.write(null, new IIOImage(img, null, null), p);
                } finally { w.dispose(); }
            }
        } catch (IOException e) { throw new Rejected("unreadable", "the image cannot be encoded"); }
        return bos.toByteArray();
    }

    /** EXIF orientation (1-8) from a JPEG APP1 segment; 1 when absent or unreadable. Only this one tag is read; nothing of the EXIF block is kept. */
    static int exifOrientation(byte[] b) {
        try {
            int i = 2;
            while (i + 4 < b.length && (b[i] & 0xff) == 0xff) {
                int marker = b[i + 1] & 0xff, len = ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
                if (marker == 0xda || len < 2) return 1;
                if (marker == 0xe1 && i + 10 < b.length && b[i + 4] == 'E' && b[i + 5] == 'x' && b[i + 6] == 'i' && b[i + 7] == 'f') {
                    int t = i + 10;   // TIFF header
                    boolean le = b[t] == 'I';
                    int ifd = t + u32(b, t + 4, le);
                    int n = u16(b, ifd, le);
                    for (int k = 0; k < n; k++) {
                        int e = ifd + 2 + k * 12;
                        if (e + 12 > b.length) return 1;
                        if (u16(b, e, le) == 0x0112) { int v = u16(b, e + 8, le); return v >= 1 && v <= 8 ? v : 1; }
                    }
                    return 1;
                }
                i += 2 + len;
            }
        } catch (RuntimeException e) { return 1; }
        return 1;
    }
    private static int u16(byte[] b, int o, boolean le) { return le ? (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) : ((b[o] & 0xff) << 8) | (b[o + 1] & 0xff); }
    private static int u32(byte[] b, int o, boolean le) { return le ? u16(b, o, true) | (u16(b, o + 2, true) << 16) : (u16(b, o, false) << 16) | u16(b, o + 2, false); }

    static BufferedImage orient(BufferedImage img, int o) {
        if (o <= 1 || o > 8) return img;
        int w = img.getWidth(), h = img.getHeight();
        boolean swap = o >= 5;
        AffineTransform t = new AffineTransform();
        switch (o) {
            case 2 -> { t.scale(-1, 1); t.translate(-w, 0); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.scale(1, -1); t.translate(0, -h); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { return img; }
        }
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try { g.drawImage(img, t, null); } finally { g.dispose(); }
        return out;
    }

    static String mb(int bytes) { return (bytes % (1024 * 1024) == 0 ? String.valueOf(bytes / (1024 * 1024)) : String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024))) + " MB"; }

    /** A safe display / download file name: no path, no control or quote characters, at most 120 characters, extension matching the stored type. */
    public static String fileName(String raw, String contentType) {
        String ext = switch (contentType) { case JPEG -> ".jpg"; case PNG -> ".png"; default -> ".pdf"; };
        String s = raw == null ? "" : raw;
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) s = s.substring(slash + 1);
        s = s.replaceAll("[\\p{Cntrl}\"<>:|?*;]", "").strip();
        int dot = s.lastIndexOf('.');
        String stem = dot > 0 ? s.substring(0, dot) : s;
        if (stem.isBlank()) stem = contentType.startsWith("image/") ? "photo" : "document";
        if (stem.length() > 120) stem = stem.substring(0, 120);
        return stem + ext;
    }
}
