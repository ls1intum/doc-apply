package de.tum.cit.aet.core.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class DateNormalizerTest {

    /**
     * Slash dates are read as US month/day unless the first part is greater than 12, and two-digit years below 30 map
     * to the 2000s while the rest map to the 1900s.
     *
     * @param input the raw date string
     * @param expected the expected ISO date
     */
    @ParameterizedTest(name = "should normalize \"{0}\" to {1}")
    @CsvSource(
        {
            "1990-01-01,                1990-01-01",
            "01.01.1990,                1990-01-01",
            "31.12.1985,                1985-12-31",
            "01/15/1990,                1990-01-15",
            "15/01/1990,                1990-01-15",
            "01/01/29,                  2029-01-01",
            "01/01/30,                  1930-01-01",
            "01/01/99,                  1999-01-01",
            "'January 1, 1990',         1990-01-01",
            "'Jan 1, 1990',             1990-01-01",
            "'Jan 1st, 1990',           1990-01-01",
            "'January 2nd, 1990',       1990-01-02",
            "'Mar 3rd, 1990',           1990-03-03",
            "'April 4th, 1990',         1990-04-04",
            "'  1990-01-01  ',          1990-01-01",
        }
    )
    void shouldNormalizeValidDates(String input, String expected) {
        assertThat(DateNormalizer.normalize(input)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "should return null for unparseable input \"{0}\"")
    @ValueSource(strings = { "not a date", "31/02/1990", "13/13/1990", "1899-12-31", "3000-01-01" })
    void shouldReturnNullForUnparseableInput(String input) {
        assertThat(DateNormalizer.normalize(input)).isNull();
    }

    @ParameterizedTest(name = "should return null for blank input \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = { "   " })
    void shouldReturnNullForEmptyOrNullInput(String input) {
        assertThat(DateNormalizer.normalize(input)).isNull();
    }
}
