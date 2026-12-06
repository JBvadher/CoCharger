package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.storage.FileStorage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ChargerPhotosTest {

    final Map<String, byte[]> files = new HashMap<>();
    final FileStorage storage = new FileStorage() {
        @Override
        public void save(String key, byte[] content) {
            files.put(key, content);
        }

        @Override
        public byte[] read(String key) {
            return files.get(key);
        }

        @Override
        public void delete(String key) {
            files.remove(key);
        }
    };
    final ChargerPhotos photos = new ChargerPhotos(storage, new ChargerProperties(5 * 1024 * 1024, 10, 1920));

    @Test
    void pngIsReEncodedAsJpegWithoutMetadata() throws Exception {
        byte[] upload = TestImages.pngWithMetadata(800, 600);
        assertThat(new String(upload, StandardCharsets.ISO_8859_1)).contains(TestImages.SECRET);

        ChargerPhotos.Stored stored = photos.store(7, upload);

        assertThat(stored.key()).matches("charger-photos/7/[0-9a-f-]{36}\\.jpg");
        assertThat(stored.contentType()).isEqualTo("image/jpeg");
        assertThat(stored.width()).isEqualTo(800);
        assertThat(stored.height()).isEqualTo(600);
        byte[] saved = files.get(stored.key());
        assertThat(stored.sizeBytes()).isEqualTo(saved.length);
        assertThat(new String(saved, StandardCharsets.ISO_8859_1)).doesNotContain(TestImages.SECRET).doesNotContain("Exif");
        assertThat(ImageIO.read(new ByteArrayInputStream(saved))).isNotNull();
    }

    @Test
    void largePhotosAreScaledDown() throws Exception {
        ChargerPhotos.Processed processed = photos.process(TestImages.image("jpeg", 3000, 2000));
        assertThat(processed.width()).isEqualTo(1920);
        assertThat(processed.height()).isEqualTo(1280);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(processed.jpeg()));
        assertThat(image.getWidth()).isEqualTo(1920);
    }

    @Test
    void portraitPhotosAreAccepted() {
        assertThat(photos.process(TestImages.image("png", 600, 800)).height()).isEqualTo(800);
    }

    @Test
    void nonImagesOtherFormatsAndTinyImagesAreRejected() {
        assertField(() -> photos.process("%PDF-1.7 not a photo".getBytes(StandardCharsets.US_ASCII)), "INVALID_IMAGE_FILE");
        assertField(() -> photos.process(TestImages.image("gif", 800, 600)), "INVALID_IMAGE_FILE");
        assertField(() -> photos.process(TestImages.image("bmp", 800, 600)), "INVALID_IMAGE_FILE");
        assertField(() -> photos.process(TestImages.image("png", 300, 200)), "IMAGE_TOO_SMALL");
        assertField(() -> photos.process(new byte[0]), "REQUIRED");
        byte[] truncated = java.util.Arrays.copyOf(TestImages.image("png", 800, 600), 60);
        assertField(() -> photos.process(truncated), "INVALID_IMAGE_FILE");
    }

    @Test
    void oversizedUploadIs413() {
        ChargerPhotos small = new ChargerPhotos(storage, new ChargerProperties(2048, 10, 1920));
        assertThatThrownBy(() -> small.process(new byte[4096]))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE));
    }

    private static void assertField(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String fieldCode) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
            assertThat(e.fieldErrors().getFirst().code()).isEqualTo(fieldCode);
        });
    }
}
