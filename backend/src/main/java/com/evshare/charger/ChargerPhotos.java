package com.evshare.charger;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.storage.FileStorage;
import com.evshare.storage.StoredFiles;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * Validates, cleans and stores listing photos. Only JPEG and PNG files are accepted, recognised
 * by decoding them (never by file name or client content type). The image is decoded, scaled
 * down to {@link ChargerProperties#photoMaxEdgePx()} and re-encoded as a new JPEG, which drops
 * all metadata such as EXIF and GPS position (BR-PRIV-05) and anything hidden in the original
 * file. Dimensions are checked before decoding, so oversized "pixel bombs" are refused cheaply.
 */
@Component
class ChargerPhotos {

    static final String JPEG = "image/jpeg";
    static final int MIN_WIDTH = 400;
    static final int MIN_HEIGHT = 300;
    static final long MAX_PIXELS = 50_000_000L;
    private static final Set<String> FORMATS = Set.of("jpeg", "png");

    private final FileStorage storage;
    private final ChargerProperties properties;

    ChargerPhotos(FileStorage storage, ChargerProperties properties) {
        this.storage = storage;
        this.properties = properties;
    }

    /** Validates and re-encodes the upload, then stores it; the file is removed on rollback. */
    Stored store(long chargerId, byte[] content) {
        Processed photo = process(content);
        String key = "charger-photos/" + chargerId + "/" + UUID.randomUUID() + ".jpg";
        StoredFiles.saveUntilRollback(storage, key, photo.jpeg());
        return new Stored(key, JPEG, photo.width(), photo.height(), photo.jpeg().length);
    }

    byte[] read(String key) {
        return storage.read(key);
    }

    void deleteAfterCommit(String key) {
        StoredFiles.deleteAfterCommit(storage, key);
    }

    Processed process(byte[] content) {
        if (content == null || content.length == 0) {
            throw ApiException.invalidField("file", "REQUIRED", "Choose a photo to upload.");
        }
        if (content.length > properties.maxPhotoBytes()) {
            throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE.defaultMessage(),
                    Map.of("maxBytes", properties.maxPhotoBytes()));
        }
        BufferedImage source = decode(content);
        int edge = properties.photoMaxEdgePx();
        double scale = Math.min(1.0, (double) edge / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE); // transparent PNG areas become white
            g.fillRect(0, 0, width, height);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return new Processed(encodeJpeg(target), width, height);
    }

    private static BufferedImage decode(byte[] content) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                throw invalidFile();
            }
            ImageReader reader = readers.next();
            try {
                if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    throw invalidFile();
                }
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    throw ApiException.invalidField("file", "IMAGE_TOO_LARGE",
                            "The photo has too many pixels (max 50 megapixels).");
                }
                if (Math.max(width, height) < MIN_WIDTH || Math.min(width, height) < MIN_HEIGHT) {
                    throw ApiException.invalidField("file", "IMAGE_TOO_SMALL",
                            "Photos must be at least " + MIN_WIDTH + " × " + MIN_HEIGHT + " pixels.");
                }
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw invalidFile();
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException api) {
                throw api;
            }
            throw invalidFile();
        }
    }

    private static byte[] encodeJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.85f);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("Could not encode photo", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static ApiException invalidFile() {
        return ApiException.invalidField("file", "INVALID_IMAGE_FILE", "Upload a JPEG or PNG photo.");
    }

    record Processed(byte[] jpeg, int width, int height) {
    }

    record Stored(String key, String contentType, int width, int height, int sizeBytes) {
    }
}
