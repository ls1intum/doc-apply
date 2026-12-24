package de.tum.cit.aet.core.util;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Turns photos upright. Cameras store the pixels as the sensor saw them and note the rotation in the metadata, which is
 * lost when an image is written again.
 */
public final class ImageOrientationUtil {

    private static final short JPEG_START = (short) 0xFFD8;
    private static final int FIRST_SEGMENT_MARKER = 0xFFC0;
    private static final int START_OF_SCAN = 0xFFDA;
    private static final int EXIF_MARKER = 0xFFE1;
    private static final byte[] EXIF_HEADER = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
    private static final int ORIENTATION_TAG = 0x0112;
    private static final int UPRIGHT = 1;

    private ImageOrientationUtil() {}

    /**
     * Reads how the camera was held when a photo was taken.
     *
     * @param content the content of the image file
     * @return the EXIF orientation from 1 to 8, where 1 means upright and stands for images without this information
     */
    public static int readOrientation(byte[] content) {
        ByteBuffer file = ByteBuffer.wrap(content);
        try {
            if (file.getShort() != JPEG_START) {
                return UPRIGHT;
            }
            while (true) {
                int marker = Short.toUnsignedInt(file.getShort());
                if (marker < FIRST_SEGMENT_MARKER || marker == START_OF_SCAN) {
                    return UPRIGHT;
                }
                byte[] segment = new byte[Short.toUnsignedInt(file.getShort()) - 2];
                file.get(segment);
                if (marker == EXIF_MARKER && startsWithExifHeader(segment)) {
                    return parseOrientation(segment);
                }
            }
        } catch (BufferUnderflowException | IndexOutOfBoundsException | NegativeArraySizeException e) {
            return UPRIGHT;
        }
    }

    /**
     * Rotates and mirrors an image so that it is upright without its metadata.
     *
     * @param image       the image as stored
     * @param orientation the EXIF orientation of the image
     * @return the upright image, or the given one when nothing has to change
     */
    public static BufferedImage turnUpright(BufferedImage image, int orientation) {
        int width = image.getWidth();
        int height = image.getHeight();
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
            default -> null;
        };
        if (transform == null) {
            return image;
        }
        boolean isTurned = orientation >= 5;
        BufferedImage upright = new BufferedImage(isTurned ? height : width, isTurned ? width : height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = upright.createGraphics();
        graphics.drawImage(image, transform, null);
        graphics.dispose();
        return upright;
    }

    private static boolean startsWithExifHeader(byte[] segment) {
        return segment.length > EXIF_HEADER.length && Arrays.equals(segment, 0, EXIF_HEADER.length, EXIF_HEADER, 0, EXIF_HEADER.length);
    }

    private static int parseOrientation(byte[] exif) {
        ByteBuffer tiff = ByteBuffer.wrap(exif, EXIF_HEADER.length, exif.length - EXIF_HEADER.length).slice();
        tiff.order(tiff.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int directory = tiff.getInt(4);
        int entryCount = Short.toUnsignedInt(tiff.getShort(directory));
        for (int i = 0; i < entryCount; i++) {
            int entry = directory + 2 + i * 12;
            if (Short.toUnsignedInt(tiff.getShort(entry)) == ORIENTATION_TAG) {
                return tiff.getShort(entry + 8);
            }
        }
        return UPRIGHT;
    }
}
