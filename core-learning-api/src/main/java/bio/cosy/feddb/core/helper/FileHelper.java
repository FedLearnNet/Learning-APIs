package bio.cosy.feddb.core.helper;

import bio.cosy.feddb.core.base.BaseFileEntity;
import jodd.net.MimeTypes;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;


public class FileHelper {

    public static void createOutputZip(ByteArrayOutputStream output, Map<String, Object> fields, Map<String, File> files) {
        try (ZipOutputStream zos = new ZipOutputStream(output)) {
            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                String value = String.valueOf(entry.getValue());
                String extension = "txt";
                byte[] content = value.getBytes();
                if (value.contains(";base64,")) {
                    String[] parts = value.split(",", 2);
                    if (isValidBase64(parts[1])) {
                        String mimeType = parts[0].replace("data:", "").replace(";base64", "");
                        extension = getExtensionFromMimeType(mimeType);
                        if (extension == null) {
                            throw new IllegalArgumentException("Unsupported MIME type: " + mimeType);
                        }
                        content = Base64.getDecoder().decode(parts[1]);
                    }
                }
                addFileToZip(zos, entry.getKey() + "." + extension, content);
            }
            for (Map.Entry<String, File> entry : files.entrySet()) {
                addFileToZip(zos, entry.getKey(), Files.readAllBytes(entry.getValue().toPath()));
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid ZIP", e);
        }
    }

    public static byte[] filesToZip(Map<BaseFileEntity, File> fileMap) throws UncheckedIOException {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Map.Entry<BaseFileEntity, File> entry : fileMap.entrySet()) {
                File f = entry.getValue();
                if (f == null || !f.exists() || !f.isFile()) {
                    continue;
                }
                String entryName = entry.getKey().getFileName();
                ZipEntry zipEntry = new ZipEntry(entryName);
                zipEntry.setSize(f.length());
                zipEntry.setTime(f.lastModified());
                zos.putNextEntry(zipEntry);
                Files.copy(f.toPath(), zos);
                zos.closeEntry();
            }

            zos.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create file zip", e);
        }
    }

    public static List<File> unzip(InputStream zip, Path targetDir) throws IOException {
        Path root = targetDir.toAbsolutePath().normalize();
        List<File> extracted = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(zip)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                Path target = root.resolve(entry.getName()).normalize();
                if (!target.startsWith(root)) {
                    throw new IOException("Blocked zip entry outside of the target directory: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    extracted.add(target.toFile());
                }
                in.closeEntry();
            }
        }
        return extracted;
    }

    public static byte[] textsToZip(Map<String, String> texts) throws UncheckedIOException {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            try (ZipOutputStream zos = new ZipOutputStream(baos)) {
                for (Map.Entry<String, String> entry : texts.entrySet()) {
                    addFileToZip(zos, entry.getKey(), entry.getValue().getBytes(StandardCharsets.UTF_8));
                }
            }
            return baos.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create file zip", e);
        }
    }

    public static byte[] filesToZipByPath(Map<String, File> fileMap) throws UncheckedIOException {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos)) {

            for (Map.Entry<String, File> entry : fileMap.entrySet()) {
                File f = entry.getValue();
                if (f == null || !f.exists() || !f.isFile()) {
                    continue;
                }

                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setSize(f.length());
                zipEntry.setTime(f.lastModified());
                zos.putNextEntry(zipEntry);
                Files.copy(f.toPath(), zos);
                zos.closeEntry();
            }

            zos.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create file zip", e);
        }
    }

    private static boolean isValidBase64(String base64Content) {
        try {
            Base64.getDecoder().decode(base64Content);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static void addFileToZip(ZipOutputStream zos, String fileName, byte[] content) throws IOException {
        ZipEntry zipEntry = new ZipEntry(fileName);
        zos.putNextEntry(zipEntry);
        zos.write(content);
        zos.closeEntry();
    }


    public static String fileName(Path path) {
        if (path == null) {
            return "";
        }
        Path name = path.getFileName();
        if (name == null) {
            return "";
        }
        return name.toString();
    }

    private static String getExtensionFromMimeType(String mimeType) {

        String[] fileExtensions = MimeTypes.findExtensionsByMimeTypes(mimeType, false);
        if (fileExtensions.length > 0) {
            return fileExtensions[0];
        }
        return null;
    }
}
