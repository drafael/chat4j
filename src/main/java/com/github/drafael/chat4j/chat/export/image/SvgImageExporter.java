package com.github.drafael.chat4j.chat.export.image;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.parser.resources.ResourcePolicy;
import com.github.weisj.jsvg.view.FloatSize;
import com.github.weisj.jsvg.view.ViewBox;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;
import lombok.NonNull;
import org.apache.commons.lang3.Strings;

public final class SvgImageExporter {

    private static final int MAX_RASTER_DIMENSION = 4096;

    private SvgImageExporter() {
    }

    public static void export(@NonNull String source, @NonNull Path destination, @NonNull Format format) throws IOException {
        LoaderContext context = LoaderContext.builder()
                .externalResourcePolicy(ResourcePolicy.DENY_EXTERNAL)
                .build();
        var input = new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8));
        SVGDocument svg = new SVGLoader().load(input, null, context);
        if (svg == null) {
            throw new IOException("Invalid SVG image.");
        }

        BufferedImage image = render(svg, format);
        writeImage(image, destination.toAbsolutePath(), format);
    }

    private static BufferedImage render(SVGDocument svg, Format format) throws IOException {
        FloatSize size = svg.size();
        if (!Float.isFinite(size.width) || !Float.isFinite(size.height) || size.width <= 0 || size.height <= 0) {
            throw new IOException("Invalid SVG dimensions.");
        }

        double scale = Math.min(1.0, MAX_RASTER_DIMENSION / (double) Math.max(size.width, size.height));
        int width = Math.max(1, (int) Math.round(size.width * scale));
        int height = Math.max(1, (int) Math.round(size.height * scale));
        boolean transparent = format == Format.PNG;
        var image = new BufferedImage(width, height, transparent ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            if (!transparent) {
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, width, height);
            }
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            svg.render(null, graphics, new ViewBox(0, 0, width, height));
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static void writeImage(BufferedImage image, Path destination, Format format) throws IOException {
        Path temporary = Files.createTempFile(destination.getParent(), ".chat4j-image-", ".tmp");
        try {
            if (!ImageIO.write(image, format.extension(), temporary.toFile())) {
                throw new IOException("Image encoder is unavailable.");
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public enum Format {
        PNG("png"),
        JPEG("jpg");

        private final String extension;

        Format(String extension) {
            this.extension = extension;
        }

        public String extension() {
            return extension;
        }

        public Path withExtension(@NonNull Path path) {
            String name = path.getFileName().toString();
            return Strings.CI.endsWith(name, ".%s".formatted(extension))
                    || this == JPEG && Strings.CI.endsWith(name, ".jpeg")
                    ? path
                    : path.resolveSibling("%s.%s".formatted(name, extension));
        }
    }
}
