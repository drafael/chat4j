package com.github.drafael.chat4j.chat.export.image;

import com.github.drafael.chat4j.chat.export.image.SvgImageExporter.Format;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SvgImageExporterTest {

    private static final String SVG = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 80 40">
                <rect width="40" height="40" fill="#22ab7b"/>
            </svg>
            """;

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("PNG export uses viewBox dimensions and preserves transparent pixels")
    void export_whenFormatIsPng_preservesSizeColorAndTransparency() throws Exception {
        Path file = tempDir.resolve("art.png");

        SvgImageExporter.export(SVG, file, Format.PNG);

        var image = ImageIO.read(file.toFile());
        assertThat(image.getWidth()).isEqualTo(80);
        assertThat(image.getHeight()).isEqualTo(40);
        assertThat(image.getRGB(20, 20)).isEqualTo(0xff22ab7b);
        assertThat(image.getRGB(60, 20) >>> 24).isZero();
    }

    @Test
    @DisplayName("JPEG export flattens transparent areas onto white")
    void export_whenFormatIsJpeg_writesOpaqueJpeg() throws Exception {
        Path file = tempDir.resolve("art.jpeg");

        SvgImageExporter.export(SVG, file, Format.JPEG);

        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            var reader = ImageIO.getImageReaders(input).next();
            try {
                assertThat(reader.getFormatName()).isEqualToIgnoringCase("jpeg");
                reader.setInput(input);
                var image = reader.read(0);
                assertThat(image.getRGB(60, 20)).isEqualTo(Color.WHITE.getRGB());
                assertThat(image.getRGB(20, 20)).isNotEqualTo(Color.WHITE.getRGB());
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    @DisplayName("Oversized SVGs scale down without changing their aspect ratio")
    void export_whenSvgIsOversized_downscalesRaster() throws Exception {
        String source = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"8192\" height=\"256\"/>";
        Path file = tempDir.resolve("large.png");

        SvgImageExporter.export(source, file, Format.PNG);

        var image = ImageIO.read(file.toFile());
        assertThat(image.getWidth()).isEqualTo(4096);
        assertThat(image.getHeight()).isEqualTo(128);
    }

    @Test
    @DisplayName("An SVG cannot fetch a referenced image during export")
    void export_whenSvgReferencesExternalImage_doesNotFetchIt() throws Exception {
        var requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/image.png", exchange -> {
            try (exchange) {
                requests.incrementAndGet();
                exchange.sendResponseHeaders(204, -1);
            }
        });
        server.start();
        try {
            String source = """
                    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                        <image href="http://127.0.0.1:%d/image.png" width="10" height="10"/>
                        <rect x="10" y="10" width="10" height="10" fill="red"/>
                    </svg>
                    """.formatted(server.getAddress().getPort());
            Path file = tempDir.resolve("local.png");

            SvgImageExporter.export(source, file, Format.PNG);

            assertThat(requests).hasValue(0);
            assertThat(ImageIO.read(file.toFile()).getRGB(15, 15)).isEqualTo(Color.RED.getRGB());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("A malformed SVG does not replace an existing file")
    void export_whenSvgIsInvalid_preservesExistingFile() throws Exception {
        Path file = Files.writeString(tempDir.resolve("existing.png"), "existing contents");

        assertThatThrownBy(() -> SvgImageExporter.export("<svg><invalid>", file, Format.PNG))
                .isInstanceOf(IOException.class);

        assertThat(Files.readString(file)).isEqualTo("existing contents");
    }

    @Test
    @DisplayName("Save filenames get the chosen extension and honor existing JPEG aliases")
    void withExtension_whenFilenameHasAnExtension_addsOnlyTheMissingFormatSuffix() {
        assertThat(Format.JPEG.withExtension(Path.of("art.JPEG"))).isEqualTo(Path.of("art.JPEG"));
        assertThat(Format.PNG.withExtension(Path.of("art"))).isEqualTo(Path.of("art.png"));
        assertThat(Format.PNG.withExtension(Path.of("art.jpg"))).isEqualTo(Path.of("art.jpg.png"));
    }
}
