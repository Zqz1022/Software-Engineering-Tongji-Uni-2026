package cn.edu.tongji.campusforum.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import cn.edu.tongji.campusforum.common.BusinessException;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class AvatarImageProcessorTest {
    private final AvatarImageProcessor processor = new AvatarImageProcessor();

    @Test
    void convertsJpegToSquarePngAndRemovesAppendedContent() throws Exception {
        byte[] original = image("jpg", 1024, 640);
        var body = new ByteArrayOutputStream();
        body.write(original);
        body.write("<script>alert('not an image')</script>".getBytes(StandardCharsets.UTF_8));
        byte[] result = processor.normalize(new MockMultipartFile("file", "../../anything.jpg", "image/jpeg", body.toByteArray()));
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(result));
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(512);
        assertThat(new String(result, StandardCharsets.ISO_8859_1)).doesNotContain("script");
        assertThat(Arrays.copyOf(result, 8)).containsExactly((byte)137, (byte)80, (byte)78, (byte)71, (byte)13, (byte)10, (byte)26, (byte)10);
    }

    @Test
    void rejectsEmptyForgedTruncatedWrongMimeAndUnsupportedImages() throws Exception {
        for (byte[] bytes : new byte[][] {new byte[0], "<svg/>".getBytes(StandardCharsets.UTF_8),
                Arrays.copyOf(image("png", 10, 10), 30), image("gif", 10, 10)}) {
            assertInvalid(new MockMultipartFile("file", "fake.png", "image/png", bytes), "INVALID_AVATAR");
        }
        assertInvalid(new MockMultipartFile("file", "a.jpg", "image/jpeg", image("png", 10, 10)), "INVALID_AVATAR");
    }

    @Test
    void limitsBytesAndDimensionsBeforeFullDecode() throws Exception {
        assertInvalid(new MockMultipartFile("file", "big.png", "image/png", new byte[2097153]), "AVATAR_TOO_LARGE");
        assertInvalid(new MockMultipartFile("file", "wide.png", "image/png", image("png", 4097, 1)), "INVALID_AVATAR");
        assertInvalid(new MockMultipartFile("file", "tall.png", "image/png", image("png", 1, 4097)), "INVALID_AVATAR");
        byte[] atLimit = Arrays.copyOf(image("png", 2, 2), 2097152);
        assertThat(processor.normalize(new MockMultipartFile("file", "a.png", "image/png", atLimit))).isNotEmpty();
    }

    private void assertInvalid(MockMultipartFile file, String code) {
        assertThatThrownBy(() -> processor.normalize(file)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.code()).isEqualTo(code));
    }

    private byte[] image(String format, int width, int height) throws Exception {
        var source = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = source.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        var output = new ByteArrayOutputStream();
        ImageIO.write(source, format, output);
        return output.toByteArray();
    }
}
