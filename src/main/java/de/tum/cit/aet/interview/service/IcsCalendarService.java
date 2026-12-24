package de.tum.cit.aet.interview.service;

import de.tum.cit.aet.interview.domain.InterviewSlot;
import de.tum.cit.aet.job.domain.Job;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Service for generating ICS (iCalendar) files for interview appointments.
 */
@Service
public class IcsCalendarService {

    private static final int MAX_LINE_OCTETS = 75;
    private static final Pattern WEB_LINK = Pattern.compile("https?://[^\\s\\p{Cntrl}]+");

    private static final ZoneId CET_TIMEZONE = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter ICS_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    /**
     * Generates an ICS calendar file content for an interview slot.
     *
     * @param slot the interview slot
     * @param job  the job associated with the interview
     * @return the ICS file content as a String
     */
    public String generateIcsContent(InterviewSlot slot, Job job) {
        ZonedDateTime startTime = slot.getStartDateTime().atZone(CET_TIMEZONE);
        ZonedDateTime endTime = slot.getEndDateTime().atZone(CET_TIMEZONE);
        String uid = "interview-" + slot.getId() + "@docapply.tum.de";

        StringBuilder ics = new StringBuilder();
        ics.append("BEGIN:VCALENDAR\r\n");
        ics.append("VERSION:2.0\r\n");
        ics.append("PRODID:-//DocApply//Interview//EN\r\n");
        ics.append("CALSCALE:GREGORIAN\r\n");
        ics.append("METHOD:PUBLISH\r\n");
        ics.append("BEGIN:VEVENT\r\n");
        ics.append("UID:").append(uid).append("\r\n");
        ics.append("DTSTAMP:").append(ZonedDateTime.now(CET_TIMEZONE).format(ICS_DATE_FORMAT)).append("\r\n");
        ics.append("DTSTART;TZID=Europe/Berlin:").append(startTime.format(ICS_DATE_FORMAT)).append("\r\n");
        ics.append("DTEND;TZID=Europe/Berlin:").append(endTime.format(ICS_DATE_FORMAT)).append("\r\n");
        ics.append("SUMMARY:Interview: ").append(escapeIcsText(job.getTitle())).append("\r\n");

        if (slot.getLocation() != null && !slot.getLocation().isBlank()) {
            ics.append("LOCATION:").append(escapeIcsText(slot.getLocation())).append("\r\n");
        }

        boolean hasStreamLink = slot.getStreamLink() != null && !slot.getStreamLink().isBlank();

        StringBuilder description = new StringBuilder();
        description.append("Interview for: ").append(job.getTitle());
        if (hasStreamLink) {
            description.append("\nVideo Link: ").append(slot.getStreamLink());
        }
        ics.append("DESCRIPTION:").append(escapeIcsText(description.toString())).append("\r\n");

        if (hasStreamLink && WEB_LINK.matcher(slot.getStreamLink()).matches()) {
            ics.append("URL:").append(slot.getStreamLink()).append("\r\n");
        }

        ics.append("STATUS:CONFIRMED\r\n");
        ics.append("SEQUENCE:0\r\n");
        ics.append("END:VEVENT\r\n");
        ics.append("END:VCALENDAR\r\n");

        return foldLines(ics.toString());
    }

    /**
     * Generates the filename for the ICS file.
     *
     * @param slot the interview slot
     * @return the filename
     */
    public String generateFileName(InterviewSlot slot) {
        ZonedDateTime startTime = slot.getStartDateTime().atZone(CET_TIMEZONE);
        String dateStr = startTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        return "interview_" + dateStr + ".ics";
    }

    /**
     * Escapes special characters for ICS format.
     */
    private String escapeIcsText(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\r", "").replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n");
    }

    /**
     * Folds long lines, because the calendar format limits a line to 75 octets. A continuation line starts with a
     * space, and characters are never split.
     *
     * @param content the calendar content with one property per line
     * @return the content with folded lines
     */
    private String foldLines(String content) {
        StringBuilder folded = new StringBuilder();
        int lineOctets = 0;
        for (int codePoint : content.codePoints().toArray()) {
            String character = Character.toString(codePoint);
            int octets = character.getBytes(StandardCharsets.UTF_8).length;
            boolean lineBreak = codePoint == '\r' || codePoint == '\n';
            if (!lineBreak && lineOctets + octets > MAX_LINE_OCTETS) {
                folded.append("\r\n ");
                lineOctets = 1;
            }
            folded.append(character);
            lineOctets = lineBreak ? 0 : lineOctets + octets;
        }
        return folded.toString();
    }
}
