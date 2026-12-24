package de.tum.cit.aet.core.util;

import de.tum.cit.aet.notification.constants.TemplateVariable;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

@Slf4j
public class TemplateUtil {

    /**
     * Matches FreeMarker variables of the format {@code ${VARIABLE_NAME!}}.
     */
    private static final Pattern FREEMARKER_VAR_PATTERN = Pattern.compile("\\$\\{\\s*([a-zA-Z0-9_]+)!}");

    private static final Set<String> validVariables = TemplateVariable.getTemplateVariables();

    /**
     * Converts a FreeMarker HTML template to a format compatible with Quill's mention plugin.
     * Recognized variables like {@code ${APPLICANT_FIRST_NAME!}} in text nodes are replaced with
     * Quill mention HTML nodes. FreeMarker variables inside HTML attributes (e.g. href) are preserved as-is.
     *
     * @param html the input HTML containing FreeMarker variables
     * @return the HTML with mentions rendered for Quill
     */
    public static String convertFreemarkerToQuillMentions(String html) {
        try {
            Document document = Jsoup.parseBodyFragment(html);
            document.outputSettings().prettyPrint(false);

            for (TextNode textNode : document.body().textNodes()) {
                replaceFreemarkerInTextNode(textNode);
            }
            for (Element element : document.body().getAllElements()) {
                for (TextNode textNode : element.textNodes()) {
                    replaceFreemarkerInTextNode(textNode);
                }
            }

            return document.body().html();
        } catch (Exception e) {
            log.error("Failed to convert FreeMarker variables to Quill mentions.", e);
            return html;
        }
    }

    /**
     * Replaces the known FreeMarker variables in a single text node with Quill mentions. The text around them is added
     * as text nodes, so escaped characters in it stay text.
     *
     * @param textNode the text node to replace
     */
    private static void replaceFreemarkerInTextNode(TextNode textNode) {
        String text = textNode.getWholeText();
        Matcher matcher = FREEMARKER_VAR_PATTERN.matcher(text);
        int textStart = 0;
        while (matcher.find()) {
            String variable = matcher.group(1);
            if (!validVariables.contains(variable)) {
                log.warn("Unknown template variable '{}'; skipping.", variable);
                continue;
            }
            textNode.before(new TextNode(text.substring(textStart, matcher.start())));
            textNode.before(createMention(variable));
            textStart = matcher.end();
        }
        if (textStart > 0) {
            textNode.before(new TextNode(text.substring(textStart)));
            textNode.remove();
        }
    }

    /**
     * Builds the element that the Quill editor shows for a variable.
     *
     * @param variable the name of the variable, used as id, value and visible label
     * @return the mention element
     */
    private static Element createMention(String variable) {
        Element denotation = new Element("span").addClass("ql-mention-denotation-char").appendText("$");
        Element label = new Element("span").attr("contenteditable", "false").appendChild(denotation).appendText(variable);
        return new Element("span")
            .addClass("mention")
            .attr("data-index", "0")
            .attr("data-denotation-char", "")
            .attr("data-id", variable)
            .attr("data-value", variable)
            .appendChild(label);
    }

    /**
     * Converts Quill mention tags (used in HTML editors) back into
     * FreeMarker expressions for server-side rendering.
     *
     * @param html the HTML with embedded Quill mentions
     * @return HTML containing standard FreeMarker variable syntax
     */
    public static String convertQuillMentionsToFreemarker(String html) {
        try {
            Document document = Jsoup.parseBodyFragment(html);
            Elements mentionElements = document.select("span.mention");

            for (Element mention : mentionElements) {
                String variable = mention.attr("data-id");
                if (!validVariables.contains(variable)) {
                    log.warn("Unknown Quill mention data-id '{}'; keeping its text only.", variable);
                    mention.replaceWith(new TextNode(mention.text()));
                    continue;
                }

                String freemarkerVar = "${" + variable + "!}";
                mention.replaceWith(new TextNode(freemarkerVar));
            }

            return document.body().html();
        } catch (Exception e) {
            log.error("Failed to convert Quill mentions to FreeMarker variables.", e);
            return html;
        }
    }
}
