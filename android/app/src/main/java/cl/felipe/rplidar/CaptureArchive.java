package cl.felipe.rplidar;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class CaptureArchive {
    private CaptureArchive() {}
    public static void write(OutputStream output, String base, String csv, byte[] png, String metadata) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            entry(zip, base+".csv", csv.getBytes(StandardCharsets.UTF_8));
            entry(zip, base+".png", png);
            entry(zip, base+".json", metadata.getBytes(StandardCharsets.UTF_8));
        }
    }
    private static void entry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name)); zip.write(bytes); zip.closeEntry();
    }
}
