package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class AvatarImageProcessor {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_DIMENSION = 4096;
    public static final int OUTPUT_SIZE = 512;

    public byte[] normalize(MultipartFile file) {
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(413, "AVATAR_TOO_LARGE", "头像文件不能超过 2 MiB");
        }
        if (file.isEmpty()) throw invalid();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(file.getBytes()))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalid();
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                String expectedType;
                if ("JPEG".equalsIgnoreCase(format)) expectedType = "image/jpeg";
                else if ("PNG".equalsIgnoreCase(format)) expectedType = "image/png";
                else throw invalid();
                if (!expectedType.equals(file.getContentType())) throw invalid();
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                // Inspect dimensions before allocating the decoded raster.
                if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
                    throw new BusinessException(400, "INVALID_AVATAR", "图片宽高均不能超过 4096 像素");
                }
                BufferedImage source = reader.read(0);
                int side = Math.min(width, height);
                int outputSide = Math.min(side, OUTPUT_SIZE);
                var output = new BufferedImage(outputSide, outputSide, BufferedImage.TYPE_INT_ARGB);
                var graphics = output.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    int left = (width - side) / 2;
                    int top = (height - side) / 2;
                    graphics.drawImage(source, 0, 0, outputSide, outputSide, left, top, left + side, top + side, null);
                } finally {
                    graphics.dispose();
                    source.flush();
                }
                // Re-encode pixels only; no filename, metadata or appended content survives.
                try (var encoded = new ByteArrayOutputStream()) {
                    if (!ImageIO.write(output, "png", encoded)) throw new IllegalStateException("PNG encoder unavailable");
                    return encoded.toByteArray();
                } finally {
                    output.flush();
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_AVATAR", "请选择可读取的 JPEG 或 PNG 图片");
    }
}
