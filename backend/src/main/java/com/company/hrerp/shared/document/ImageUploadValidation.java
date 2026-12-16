package com.company.hrerp.shared.document;

import java.io.*;
import java.util.Iterator;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;

/** Accepts only real PNG or JPEG images of a sensible size. This is format validation, not antivirus. */
public final class ImageUploadValidation {
    private ImageUploadValidation() {}
    private static final int MAX_SIDE = 8000;

    /** Returns image/png or image/jpeg, decided by the content and never by the file name. */
    public static String mediaType(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw invalid();
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                String format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                // The size is checked from the header before any pixels are decoded.
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) throw invalid();
                reader.read(0);
                if (format.equals("png")) return "image/png";
                if (format.equals("jpeg") || format.equals("jpg")) return "image/jpeg";
                throw invalid();
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw invalid();
        }
    }
    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Use a valid PNG or JPEG image, at most " + MAX_SIDE + " pixels on each side.");
    }
}
