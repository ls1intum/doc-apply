package de.tum.cit.aet.core.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HtmlSanitizerTest {

    @Nested
    class XssPayloadStrippingTests {

        @ParameterizedTest(name = "should strip {1} from {0}")
        @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "<p>Hello</p><script>alert('xss')</script>|<script|Hello",
                "<b>Bold</b><img src=x onerror=alert(1)>|onerror|Bold",
                "<p>Text</p><iframe src='evil.com'></iframe>|<iframe|Text",
                "<svg onload=alert(1)><circle/></svg>Safe|onload|Safe",
                "<a href=\"javascript:alert(1)\">Click</a>|javascript:|Click",
                "<div onclick=\"alert(1)\">Click me</div>|onclick|Click me",
            }
        )
        void shouldStripXssPayloadWhileKeepingText(String html, String forbidden, String keptText) {
            String result = HtmlSanitizer.sanitize(html);
            assertThat(result).doesNotContain(forbidden);
            assertThat(result).doesNotContain("alert");
            assertThat(result).contains(keptText);
        }
    }

    @Nested
    class NullAndBlankInputTests {

        @Test
        void shouldReturnNullForNullAndEmptyStringForBlankInput() {
            assertThat(HtmlSanitizer.sanitize(null)).isNull();
            assertThat(HtmlSanitizer.sanitize("   ")).isEmpty();
            assertThat(HtmlSanitizer.sanitize("")).isEmpty();
        }
    }

    @Nested
    class QuillClassHandlingTests {

        @Test
        void shouldPreserveQuillAlignmentAndIndentClasses() {
            String html =
                "<p class=\"ql-align-center\">Centered</p><p class=\"ql-align-right\">Right</p><p class=\"ql-align-justify\">Justified</p>" +
                "<li class=\"ql-indent-1\">Level 1</li><li class=\"ql-indent-8\">Level 8</li>";
            String result = HtmlSanitizer.sanitize(html);
            assertThat(result).contains("ql-align-center", "ql-align-right", "ql-align-justify", "ql-indent-1", "ql-indent-8");
        }

        @ParameterizedTest(name = "should strip {1} from {0}")
        @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "<p class=\"malicious-class ql-align-center\">Text</p>|malicious-class|Text",
                "<p class=\"evil-injection\">Text</p>|class|Text",
                "<li class=\"ql-indent-0\">Zero</li>|ql-indent-0|Zero",
                "<li class=\"ql-indent-9\">Nine</li>|ql-indent-9|Nine",
                "<b class=\"ql-align-center\">Bold</b>|ql-align-center|Bold",
                "<q cite=\"javascript:x\">Quote</q>|cite|Quote",
            }
        )
        void shouldStripDisallowedClassesWhileKeepingText(String html, String forbidden, String keptText) {
            String result = HtmlSanitizer.sanitize(html);
            assertThat(result).doesNotContain(forbidden);
            assertThat(result).contains(keptText);
        }
    }

    @Nested
    class QuillMentionTests {

        @Test
        void shouldKeepOnlyMentionMarkupWhenTemplateCarriesOtherClasses() {
            String mention =
                "<span class=\"mention\" data-id=\"JOB_TITLE\"><span contenteditable=\"false\">" +
                "<span class=\"ql-mention-denotation-char\">$</span>JOB_TITLE</span></span>";

            String result = HtmlSanitizer.sanitizeQuillMentions(
                mention + "<span class=\"fixed inset-0\" contenteditable=\"true\">Text</span>"
            );

            assertThat(result).isEqualTo(mention + "<span>Text</span>");
        }
    }

    @Nested
    class QuillDataListAttributeTests {

        @ParameterizedTest(name = "should preserve data-list={0}")
        @CsvSource({ "bullet", "ordered" })
        void shouldPreserveSupportedDataListValues(String value) {
            String html = "<ol><li data-list=\"" + value + "\" class=\"ql-indent-1\">Item</li></ol>";
            String result = HtmlSanitizer.sanitize(html);
            assertThat(result).contains("data-list=\"" + value + "\"", "ql-indent-1", "Item");
        }

        @ParameterizedTest(name = "should strip data-list={0}")
        @CsvSource({ "checked", "unchecked", "malicious" })
        void shouldStripUnsupportedDataListValues(String value) {
            String html = "<ol><li data-list=\"" + value + "\">Item</li></ol>";
            String result = HtmlSanitizer.sanitize(html);
            assertThat(result).doesNotContain("data-list");
            assertThat(result).contains("Item");
        }
    }

    @Nested
    class ComplexMixedContentTests {

        @Test
        void shouldPreserveComplexQuillDocument() {
            String html =
                "<p class=\"ql-align-center\"><b>Title</b></p>" +
                "<p>Normal <i>paragraph</i></p>" +
                "<ul><li class=\"ql-indent-1\">Nested item</li></ul>" +
                "<p class=\"ql-align-right\"><a href=\"https://example.com\" target=\"_blank\">Link</a></p>";
            String result = HtmlSanitizer.sanitize(html);

            assertThat(result).contains("ql-align-center");
            assertThat(result).contains("<b>Title</b>");
            assertThat(result).contains("<i>paragraph</i>");
            assertThat(result).contains("<ul>");
            assertThat(result).contains("ql-indent-1");
            assertThat(result).contains("Nested item");
            assertThat(result).contains("ql-align-right");
            assertThat(result).contains("href=\"https://example.com\"");
            assertThat(result).contains("Link");
        }
    }
}
