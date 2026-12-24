package de.tum.cit.aet.core.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;

public final class FileUtil {

    private FileUtil() {}

    /**
     * Sanitizes a filename by replacing illegal characters with underscores and limiting the length,
     * because some file systems break on names longer than 255 characters.
     *
     * @param input the filename to sanitize
     * @return the sanitized filename
     */
    public static String sanitizeFilename(String input) {
        if (input == null || input.isBlank()) {
            return "file";
        }
        String cleaned = input.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_").trim();

        if (cleaned.length() > 120) {
            cleaned = cleaned.substring(0, 120);
        }

        return cleaned;
    }

    /**
     * Creates a directory, with its parents, that only the server's own user can open. File systems
     * without POSIX permissions keep their defaults.
     *
     * @param directory the directory to create
     * @throws IOException if the directory cannot be created or restricted
     */
    public static void createPrivateDirectory(Path directory) throws IOException {
        Files.createDirectories(directory);
        PosixFileAttributeView attributes = Files.getFileAttributeView(directory, PosixFileAttributeView.class);
        if (attributes != null) {
            attributes.setPermissions(PosixFilePermissions.fromString("rwx------"));
        }
    }
}
