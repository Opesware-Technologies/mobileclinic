package com.opeshealth.workforce.application;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Validates and re-encodes a profile photo. Accepts only JPEG or PNG whose magic bytes match the declared content type, at most 2 MB and 4096 px per side (checked from the
 * header BEFORE decoding, against decompression bombs). The pixels are re-encoded into a fresh file, which drops every metadata block (EXIF incl. GPS, XMP, comments).
 */
public final class PhotoSanitizer {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_SIDE = 4096;

    public record Clean(String contentType, byte[] bytes) {}

    public static class PhotoRejected extends RuntimeException {
        public PhotoRejected(String m) { super(m); }
    }

    private PhotoSanitizer() {}

    public static Clean sanitize(String declaredType, byte[] in) {
        if (in == null || in.length == 0) throw new PhotoRejected("a photo is required");
        if (in.length > MAX_BYTES) throw new PhotoRejected("the photo is larger than 2 MB");
        String type = declaredType == null ? "" : declaredType.split(";", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
        String format;
        if (type.equals("image/jpeg")) {
            if (!(in.length > 3 && (in[0] & 0xff) == 0xff && (in[1] & 0xff) == 0xd8 && (in[2] & 0xff) == 0xff)) throw new PhotoRejected("the file is not a JPEG image");
            format = "jpeg";
        } else if (type.equals("image/png")) {
            byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
            if (in.length < 8) throw new PhotoRejected("the file is not a PNG image");
            for (int i = 0; i < 8; i++) if (in[i] != sig[i]) throw new PhotoRejected("the file is not a PNG image");
            format = "png";
        } else {
            throw new PhotoRejected("only image/jpeg or image/png is accepted");
        }
        BufferedImage img;
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(in))) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(iis);
            if (!it.hasNext()) throw new PhotoRejected("the image cannot be read");
            ImageReader r = it.next();
            try {
                r.setInput(iis, true, true);
                if (r.getWidth(0) > MAX_SIDE || r.getHeight(0) > MAX_SIDE || r.getWidth(0) < 1 || r.getHeight(0) < 1) throw new PhotoRejected("the image is larger than " + MAX_SIDE + " pixels per side");
                img = r.read(0);
            } finally { r.dispose(); }
        } catch (IOException | RuntimeException e) {
            if (e instanceof PhotoRejected p) throw p;
            throw new PhotoRejected("the image cannot be read");
        }
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try {
            if (format.equals("jpeg")) { g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, img.getWidth(), img.getHeight()); }
            g.drawImage(img, 0, 0, null);
        } finally { g.dispose(); }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(out, format, bos)) throw new PhotoRejected("the image cannot be encoded");
        } catch (IOException e) { throw new PhotoRejected("the image cannot be encoded"); }
        byte[] clean = bos.toByteArray();
        if (clean.length > MAX_BYTES) throw new PhotoRejected("the photo is larger than 2 MB after processing");
        return new Clean("image/" + format, clean);
    }
}
