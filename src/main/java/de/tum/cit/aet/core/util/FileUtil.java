package de.tum.cit.aet.core.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import org.springframework.http.ContentDisposition;

public final class FileUtil {

    private static final String DEFAULT_FILENAME = "file";

    private FileUtil() {}

    /**
     * Sanitizes a filename by replacing illegal characters with underscores and limiting the length,
     * because some file systems break on names longer than 255 characters. Invisible formatting characters are
     * replaced too, because they can make a name look different from what it is.
     *
     * @param input the filename to sanitize
     * @return the sanitized filename
     */
    public static String sanitizeFilename(String input) {
        if (input == null || input.isBlank()) {
            return DEFAULT_FILENAME;
        }
        String cleaned = input.replaceAll("[\\\\/:*?\"<>|\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+", "_").trim();
        if (cleaned.matches("[.\\s]*")) {
            return DEFAULT_FILENAME;
        }

        if (cleaned.length() > 120) {
            cleaned = cleaned.substring(0, 120);
        }

        return cleaned;
    }

    /**
     * Builds the header value that makes a browser save a response under the given name. Names with characters outside
     * ASCII are encoded, so they reach the browser as they are.
     *
     * @param filename the name of the file, with its extension
     * @return the value for the Content-Disposition header
     */
    public static String attachmentHeader(String filename) {
        return ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString();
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
