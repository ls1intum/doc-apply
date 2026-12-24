package de.tum.cit.aet.core.constants;

/**
 * Regular expressions that several request fields are validated against.
 */
public final class ValidationPatterns {

    /** The codes of the languages the platform offers. */
    public static final String LANGUAGE = "de|en";

    /** Text on one line, without control characters. */
    public static final String SINGLE_LINE = "\\P{Cntrl}*";

    private ValidationPatterns() {}
}
