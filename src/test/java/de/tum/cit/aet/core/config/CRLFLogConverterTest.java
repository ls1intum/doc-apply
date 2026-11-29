package de.tum.cit.aet.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;

class CRLFLogConverterTest {

    private static final String INPUT_WITH_CRLF = "Test\ninput\rstring";

    @Nested
    class TransformPassThroughTests {

        @Test
        void shouldKeepCrlfWhenMarkersContainCrlfSafeMarker() {
            ILoggingEvent event = mock(ILoggingEvent.class);
            Marker marker = MarkerFactory.getMarker("CRLF_SAFE");
            List<Marker> markers = Collections.singletonList(marker);
            when(event.getMarkerList()).thenReturn(markers);
            when(event.getLoggerName()).thenReturn("com.mycompany.myapp.example.Logger");
            CRLFLogConverter converter = new CRLFLogConverter();

            assertThat(converter.transform(event, INPUT_WITH_CRLF)).isEqualTo(INPUT_WITH_CRLF);
        }

        @Test
        void shouldKeepCrlfWhenLoggerIsSafe() {
            ILoggingEvent event = mock(ILoggingEvent.class);
            when(event.getMarkerList()).thenReturn(null);
            when(event.getLoggerName()).thenReturn("org.hibernate.example.Logger");
            CRLFLogConverter converter = new CRLFLogConverter();

            assertThat(converter.transform(event, INPUT_WITH_CRLF)).isEqualTo(INPUT_WITH_CRLF);
        }
    }

    @Nested
    class TransformCrlfReplacementTests {

        @ParameterizedTest(name = "option \"{0}\"")
        @ValueSource(strings = { "", "red" })
        void shouldReplaceCrlfWithUnderscoreWhenLoggerIsNotSafeAndNoSafeMarker(String option) {
            ILoggingEvent event = mock(ILoggingEvent.class);
            when(event.getMarkerList()).thenReturn(Collections.emptyList());
            when(event.getLoggerName()).thenReturn("com.mycompany.myapp.example.Logger");
            CRLFLogConverter converter = new CRLFLogConverter();
            if (!option.isEmpty()) {
                converter.setOptionList(List.of(option));
            }

            assertThat(converter.transform(event, INPUT_WITH_CRLF)).isEqualTo("Test_input_string");
        }
    }
}
