package com.wf.wflib.flag;

import com.wf.wflib.platform.ids.Ids;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ServerFlagsTest {
    @TempDir
    Path dir;

    private void image(String file, String format, int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(3, 2, 0xFF0000);
        assertTrue(ImageIO.write(image, format, dir.resolve(file).toFile()));
    }

    @Test
    void picturesAreReadUnderTheirFileNames() throws IOException {
        image("Red Fox.png", "png", 60, 40);
        image("old.bmp", "bmp", 16, 16);
        var flags = ServerFlags.read(dir);
        assertEquals(Set.of(Ids.of("wflib", "custom/red_fox"), Ids.of("wflib", "custom/old")), flags.keySet());
        BufferedImage sent = ImageIO.read(new ByteArrayInputStream(flags.get(Ids.of("wflib", "custom/red_fox"))));
        assertEquals(60, sent.getWidth());
        assertEquals(40, sent.getHeight());
        assertEquals(0xFFFF0000, sent.getRGB(3, 2));
    }

    @Test
    void unfitFilesAreSkipped() throws IOException {
        image("wide.png", "png", 90, 40);
        image("huge.png", "png", 513, 512);
        image("tiny.png", "png", 7, 7);
        image("caf\u00e9.png", "png", 16, 16);
        Files.writeString(dir.resolve("text.png"), "no picture");
        Files.write(dir.resolve("heavy.png"), new byte[2 * 1024 * 1024 + 1]);
        assertEquals(Set.of(), ServerFlags.read(dir).keySet());
    }
}
