package com.akshaykadam.pixelboard.extension.writingtools;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * String-only hygiene for proofreading output produced by the local LLM.
 *
 * <p>This validator never rewrites, translates or "improves" the text. It only
 * removes wrapper artefacts (code fences, surrounding quotes and labels such as
 * "Texte corrige :"), extracts the body of a short "Here is the corrected text:"
 * style lead-in, drops trailing "Note:" lines and rejects responses that look
 * like explanations instead of corrected text.</p>
 */
public final class ProofreadOutputValidator {

    private static final int MAX_UNWRAP_PASSES = 6;

    private static final int MAX_PREFIX_STRIPS = 3;

    private static final int EXPLANATION_LENGTH_FACTOR = 3;

    private static final int EXPLANATION_LENGTH_SLACK = 40;

    private static final String PREFIX_LABELS =
            "texte\\s+corrig[\u00e9e]e?s?|correction|corrig[\u00e9e]e?s?|proofread"
                    + "|corrected\\s+text|corrected";

    private static final String FR_DETERMINER =
            "(?:(?:le|la|les|ton|ta|tes|votre|vos|mon|ma|mes|ce|cette|ces)\\s+)?";

    private static final String EN_DETERMINER =
            "(?:(?:the|your|our|my|this|that|these|those)\\s+)?";

    private static final String FR_META_NOUNS =
            "texte|version|phrase|paragraphe|r[\u00e9e]sultat|r[\u00e9e]ponse";

    private static final String EN_META_NOUNS =
            "text|version|sentence|paragraph|phrase|result|answer|output|revision";

    private static final String FR_CORRECTION_ADJECTIVES =
            "(?:corrig[\u00e9e]e?s?|r[\u00e9e]vis[\u00e9e]e?s?|finale?s?)";

    private static final String EN_CORRECTION_ADJECTIVES =
            "(?:corrected|proofread|proofreaded|fixed|revised|final)";

    private static final String CONVERSATIONAL_PREAMBLE =
            "(?:(?:sure|certainly|of\\s+course|ok(?:ay)?|bien\\s+s[\u00fb]r|d'accord|voil[\u00e0a])"
                    + "\\s*[,!.:\uff1a]\\s*)?";

    private static final String FR_STRONG_LEAD =
            "voici\\s+" + FR_DETERMINER
                    + "(?:(?:" + FR_META_NOUNS + ")\\s+" + FR_CORRECTION_ADJECTIVES
                    + "|correction|ce\\s+que\\s+j['\u2019]ai\\s+corrig[\u00e9e]e?s?)";

    private static final String EN_STRONG_LEAD =
            "here(?:'s|\\s+is|\\s+are)\\s+" + EN_DETERMINER
                    + "(?:" + EN_CORRECTION_ADJECTIVES + "\\s+(?:" + EN_META_NOUNS + ")s?"
                    + "|correction)";

    private static final String FR_GENERIC_LEAD =
            "voici(?:\\s+" + FR_DETERMINER + "(?:" + FR_META_NOUNS + ")s?)?";

    private static final String EN_GENERIC_LEAD =
            "here(?:'s|\\s+is|\\s+are)\\s+" + EN_DETERMINER
                    + "(?:" + EN_META_NOUNS + ")s?";

    private static final int PATTERN_FLAGS = Pattern.CASE_INSENSITIVE
            | Pattern.UNICODE_CASE
            | Pattern.UNICODE_CHARACTER_CLASS;

    private static final Pattern PREFIX_PATTERN = Pattern.compile(
            "^(?:" + PREFIX_LABELS + ")\\s*[\uff1a:]\\s*",
            PATTERN_FLAGS);

    private static final Pattern BOLD_PREFIX_PATTERN = Pattern.compile(
            "^(\\*\\*|__)(?:" + PREFIX_LABELS
                    + ")(?:\\s*[\uff1a:]\\s*\\1|\\1\\s*[\uff1a:])\\s*",
            PATTERN_FLAGS);

    private static final Pattern LEAD_IN_PATTERN = Pattern.compile(
            "^" + CONVERSATIONAL_PREAMBLE
                    + "(?:"
                    + "(?:" + FR_STRONG_LEAD + "|" + EN_STRONG_LEAD + ")"
                    + "\\s*(?:[\uff1a:]|[.\u3002]|\\r?\\n)\\s*"
                    + "|(?:" + FR_GENERIC_LEAD + "|" + EN_GENERIC_LEAD + ")"
                    + "\\s*(?:[\uff1a:]|\\r?\\n)\\s*"
                    + ")",
            PATTERN_FLAGS);

    private static final Pattern STRONG_META_PREFIX_PATTERN = Pattern.compile(
            "^" + CONVERSATIONAL_PREAMBLE
                    + "(?:" + FR_STRONG_LEAD + "|" + EN_STRONG_LEAD + ")\\b",
            PATTERN_FLAGS);

    private static final Pattern NOTE_LABEL_PATTERN = Pattern.compile(
            "^(?:note|nb|n\\.b\\.|explanation|explication|remarque|remarques?)\\s*[\uff1a:]"
                    + "|^(?:explanation|explication)\\s*$",
            PATTERN_FLAGS);

    private static final Pattern TRAILING_NOTE_PATTERN = Pattern.compile(
            "^(?:note|nb|n\\.b\\.|explanation|explication|remarque|remarques?"
                    + "|correction|corrig[\u00e9e]e?s?|modifications?|changements?)"
                    + "\\s*[\uff1a:]"
                    + "|^(?:j'ai\\s+corrig[\u00e9e]e?"
                    + "|i\\s+(?:have\\s+)?(?:corrected|fixed|changed))\\b",
            PATTERN_FLAGS);

    private static final Pattern META_START_PATTERN = Pattern.compile(
            "^(?:j'ai\\s+corrig[\u00e9e]e?"
                    + "|i\\s+(?:have\\s+)?(?:corrected|fixed|changed)\\b"
                    + "|(?:sure|certainly|of\\s+course|ok(?:ay)?|bien\\s+s[\u00fb]r|d'accord|voil[\u00e0a])"
                    + "\\s*[,!.:\uff1a])",
            PATTERN_FLAGS);

    private static final Pattern LIST_MARKER_PATTERN =
            Pattern.compile("^(?:[-*\u2022\u2013\u2014]|\\d+[.)])\\s+");

    private static final Pattern HEADING_MARKER_PATTERN =
            Pattern.compile("^#{1,6}\\s+");

    private static final Pattern LEADING_EMPHASIS_PATTERN =
            Pattern.compile("^[*_]{1,2}");

    private static final Pattern ELISION_PREFIX_PATTERN = Pattern.compile(
            "^(?:'cause|'cos|'cuz|'em|'til|'tis|'twas|'tween|'round|'bout|'nother|'cept"
                    + "|'gainst|'neath|'ere)\\b",
            PATTERN_FLAGS);

    private static final Pattern WORD_SPLIT_PATTERN =
            Pattern.compile("[^\\p{L}\\p{N}]+");

    private ProofreadOutputValidator() {
    }

    /**
     * Removes wrapper artefacts from a raw proofreading response, extracts the
     * body of a short meta lead-in, drops trailing note lines and rejects
     * responses that still look like explanations.
     *
     * @param rawOutput    raw text returned by the local model, may be null
     * @param originalText the text that was sent to the model, may be null
     * @return the cleaned corrected text, the trimmed original when the output
     *         looks unusable or nothing usable remains, or an empty string only
     *         when the original text is null or blank
     */
    public static String sanitize(String rawOutput, String originalText) {
        String original = trimWhitespace(originalText == null ? "" : originalText);
        if (rawOutput == null) {
            return original;
        }
        String value = trimWhitespace(rawOutput);
        for (int pass = 0; pass < MAX_UNWRAP_PASSES; pass++) {
            String previous = value;
            value = stripCodeFence(value);
            value = stripSurroundingQuotes(value);
            value = stripPrefix(value, original);
            value = extractLeadIn(value, original);
            value = trimWhitespace(value);
            if (value.equals(previous)) {
                break;
            }
        }
        value = stripTrailingNotes(value, original);
        if (value.isEmpty()) {
            return original;
        }
        if (looksLikeExplanation(value, original)) {
            return original;
        }
        if (!original.isEmpty()
                && value.length() > original.length() * EXPLANATION_LENGTH_FACTOR
                        + EXPLANATION_LENGTH_SLACK) {
            return original;
        }
        return value;
    }

    /**
     * Reports whether the output looks like model chatter (a meta lead-in at
     * the start, a trailing note line, a markdown fence, or a long response
     * unrelated to the input) rather than corrected text. A legitimate
     * sentence that merely starts with "Voici" or "Here is" (for example
     * "Voici ma maison." or "Here is my plan.") is not an explanation.
     */
    public static boolean looksLikeExplanation(String output, String originalText) {
        if (output == null) {
            return false;
        }
        String value = trimWhitespace(output);
        if (value.isEmpty()) {
            return false;
        }
        if (value.contains("```")) {
            return true;
        }
        String original = trimWhitespace(originalText == null ? "" : originalText);
        String normalized = normalizeFirstLine(value, true);
        if (startsWithUnsharedMetaLabel(normalized, original)) {
            return true;
        }
        String[] lines = normalized.split("\\r?\\n|\\r");
        for (int i = 1; i < lines.length; i++) {
            String line = stripLeadingMarkers(lines[i], true);
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = TRAILING_NOTE_PATTERN.matcher(line);
            if (matcher.lookingAt()
                    && !isSharedLabel(line.substring(0, matcher.end()), original)) {
                return true;
            }
        }
        if (!original.isEmpty()
                && value.length() > original.length() * EXPLANATION_LENGTH_FACTOR
                        + EXPLANATION_LENGTH_SLACK) {
            return !sharesWord(value, original);
        }
        return false;
    }

    private static String stripCodeFence(String value) {
        String trimmed = trimWhitespace(value);
        if (trimmed.length() < 6
                || !trimmed.startsWith("```")
                || !trimmed.endsWith("```")) {
            return trimmed;
        }
        String inner = trimmed.substring(3, trimmed.length() - 3);
        int newline = indexOfNewline(inner);
        if (newline >= 0) {
            String firstLine = trimWhitespace(inner.substring(0, newline));
            if (firstLine.isEmpty() || firstLine.matches("[A-Za-z0-9_+.-]{1,24}")) {
                inner = inner.substring(newline + 1);
            }
        }
        return trimWhitespace(inner);
    }

    private static int indexOfNewline(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\n' || c == '\r') {
                return i;
            }
        }
        return -1;
    }

    private static int lastLineStart(String value) {
        for (int i = value.length() - 1; i >= 0; i--) {
            char c = value.charAt(i);
            if (c == '\n' || c == '\r') {
                return i + 1;
            }
        }
        return 0;
    }

    private static String stripSurroundingQuotes(String value) {
        String trimmed = trimWhitespace(value);
        int length = trimmed.length();
        if (length < 2) {
            return trimmed;
        }
        char first = trimmed.charAt(0);
        char last = trimmed.charAt(length - 1);
        if (first == '"' && last == '"') {
            if (trimmed.indexOf('"', 1) == length - 1) {
                return trimWhitespace(trimmed.substring(1, length - 1));
            }
            return trimmed;
        }
        if (first == '\'' && last == '\'') {
            // Only strip single straight quotes when both ends are quotes and the
            // leading apostrophe is not an elision (for example "'Cause I said so").
            if (ELISION_PREFIX_PATTERN.matcher(trimmed).lookingAt()) {
                return trimmed;
            }
            return trimWhitespace(trimmed.substring(1, length - 1));
        }
        if (first == '\u201c' && last == '\u201d') {
            if (trimmed.indexOf('\u201c', 1) < 0
                    && trimmed.indexOf('\u201d', 1) == length - 1) {
                return trimWhitespace(trimmed.substring(1, length - 1));
            }
            return trimmed;
        }
        if (first == '\u2018' && last == '\u2019') {
            return trimWhitespace(trimmed.substring(1, length - 1));
        }
        if (first == '\u00ab' && last == '\u00bb') {
            return trimWhitespace(trimmed.substring(1, length - 1));
        }
        return trimmed;
    }

    private static String stripPrefix(String value, String original) {
        String current = trimWhitespace(value);
        for (int i = 0; i < MAX_PREFIX_STRIPS; i++) {
            Matcher matcher = BOLD_PREFIX_PATTERN.matcher(current);
            if (!matcher.lookingAt()) {
                matcher = PREFIX_PATTERN.matcher(current);
            }
            if (!matcher.lookingAt()) {
                break;
            }
            String label = current.substring(0, matcher.end());
            if (isSharedLabel(label, original)) {
                // The original itself starts with this label: it is user content.
                break;
            }
            String next = trimWhitespace(current.substring(matcher.end()));
            if (next.equals(current)) {
                break;
            }
            current = next;
        }
        return current;
    }

    /**
     * Extracts the body that follows a short meta lead-in such as
     * "Here is the corrected text:\n<body>" or "Voici le texte corrige : <body>".
     * Returns the value unchanged when no lead-in is present, when nothing
     * follows it, or when the original text itself starts with the same lead-in.
     */
    private static String extractLeadIn(String value, String original) {
        String candidate = normalizeFirstLine(value, false);
        Matcher matcher = LEAD_IN_PATTERN.matcher(candidate);
        if (!matcher.lookingAt()) {
            return value;
        }
        String matched = candidate.substring(0, matcher.end());
        if (isSharedLabel(matched, original)) {
            return value;
        }
        String remainder = trimWhitespace(candidate.substring(matcher.end()));
        if (remainder.isEmpty()) {
            return value;
        }
        return remainder;
    }

    /**
     * Removes trailing lines such as "Note: ...", "Explanation: ..." or
     * "Explication : ..." that the model appended after the corrected text.
     * A trailing line is kept when the original text starts with the same label
     * or already contains that line, because it is then part of the user's own
     * content.
     */
    private static String stripTrailingNotes(String value, String original) {
        String current = trimWhitespace(value);
        String normalizedOriginal = normalizeForLabelCompare(original);
        while (!current.isEmpty()) {
            int lineStart = lastLineStart(current);
            String rawLine = trimWhitespace(current.substring(lineStart));
            if (rawLine.isEmpty()) {
                current = trimWhitespace(current.substring(0, lineStart));
                continue;
            }
            String normalizedLine = stripLeadingMarkers(rawLine, true);
            Matcher matcher = TRAILING_NOTE_PATTERN.matcher(normalizedLine);
            if (!matcher.lookingAt()) {
                break;
            }
            String label = normalizedLine.substring(0, matcher.end());
            if (isSharedLabel(label, original)) {
                // The original itself starts with this label: keep the line.
                break;
            }
            String normalizedRawLine = normalizeForLabelCompare(rawLine);
            if (!normalizedRawLine.isEmpty()
                    && normalizedOriginal.contains(normalizedRawLine)) {
                // The line is also part of the original text: keep it.
                break;
            }
            current = trimWhitespace(current.substring(0, lineStart));
        }
        return current;
    }

    /**
     * Returns true when a meta label at the start of the normalized value is
     * not also the label the original text itself starts with.
     */
    private static boolean startsWithUnsharedMetaLabel(String normalizedValue, String original) {
        Matcher matcher = LEAD_IN_PATTERN.matcher(normalizedValue);
        if (matcher.lookingAt()
                && !isSharedLabel(normalizedValue.substring(0, matcher.end()), original)) {
            return true;
        }
        matcher = STRONG_META_PREFIX_PATTERN.matcher(normalizedValue);
        if (matcher.lookingAt()
                && !isSharedLabel(normalizedValue.substring(0, matcher.end()), original)) {
            return true;
        }
        matcher = NOTE_LABEL_PATTERN.matcher(normalizedValue);
        if (matcher.lookingAt()
                && !isSharedLabel(normalizedValue.substring(0, matcher.end()), original)) {
            return true;
        }
        matcher = META_START_PATTERN.matcher(normalizedValue);
        if (matcher.lookingAt()
                && !isSharedLabel(normalizedValue.substring(0, matcher.end()), original)) {
            return true;
        }
        matcher = BOLD_PREFIX_PATTERN.matcher(normalizedValue);
        if (matcher.lookingAt()
                && !isSharedLabel(normalizedValue.substring(0, matcher.end()), original)) {
            return true;
        }
        matcher = PREFIX_PATTERN.matcher(normalizedValue);
        return matcher.lookingAt()
                && !isSharedLabel(normalizedValue.substring(0, matcher.end()), original);
    }

    /**
     * Reports whether the original text starts with the same label as the one
     * found at the start of the output. Both sides are compared after
     * lowercasing, removing accents, collapsing whitespace and dropping
     * trailing punctuation, and the label must end on a word boundary.
     */
    private static boolean isSharedLabel(String label, String original) {
        String normalizedLabel = normalizeForLabelCompare(label);
        if (normalizedLabel.isEmpty()) {
            return false;
        }
        String normalizedOriginal = normalizeForLabelCompare(original);
        if (!normalizedOriginal.startsWith(normalizedLabel)) {
            return false;
        }
        if (normalizedOriginal.length() == normalizedLabel.length()) {
            return true;
        }
        char next = normalizedOriginal.charAt(normalizedLabel.length());
        return !Character.isLetterOrDigit(next);
    }

    /**
     * Lowercases, strips accents, collapses whitespace and removes trailing
     * punctuation so labels can be compared regardless of casing, accents,
     * spacing or the separator punctuation chosen by the model.
     */
    private static String normalizeForLabelCompare(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String decomposed = Normalizer.normalize(
                text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder builder = new StringBuilder(decomposed.length());
        boolean pendingSpace = false;
        for (int i = 0; i < decomposed.length(); i++) {
            char c = decomposed.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) {
                continue;
            }
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                pendingSpace = builder.length() > 0;
                continue;
            }
            if (pendingSpace) {
                builder.append(' ');
                pendingSpace = false;
            }
            builder.append(c);
        }
        int end = builder.length();
        while (end > 0 && isTrailingLabelPunctuation(builder.charAt(end - 1))) {
            end--;
        }
        while (end > 0 && builder.charAt(end - 1) == ' ') {
            end--;
        }
        return builder.substring(0, end);
    }

    private static boolean isTrailingLabelPunctuation(char c) {
        return ".,;:!?\u2026\u3002\uff0c\uff1b\uff1a\uff01\uff1f\u3001".indexOf(c) >= 0;
    }

    private static String normalizeFirstLine(String value, boolean stripEmphasis) {
        int newline = indexOfNewline(value);
        if (newline < 0) {
            return stripLeadingMarkers(value, stripEmphasis);
        }
        String firstLine = value.substring(0, newline);
        return stripLeadingMarkers(firstLine, stripEmphasis) + value.substring(newline);
    }

    private static String stripLeadingMarkers(String line, boolean stripEmphasis) {
        String normalized = trimWhitespace(line);
        boolean changed = true;
        while (changed && !normalized.isEmpty()) {
            changed = false;
            Matcher marker = LIST_MARKER_PATTERN.matcher(normalized);
            if (marker.lookingAt()) {
                normalized = trimWhitespace(normalized.substring(marker.end()));
                changed = true;
                continue;
            }
            marker = HEADING_MARKER_PATTERN.matcher(normalized);
            if (marker.lookingAt()) {
                normalized = trimWhitespace(normalized.substring(marker.end()));
                changed = true;
                continue;
            }
            if (stripEmphasis) {
                marker = LEADING_EMPHASIS_PATTERN.matcher(normalized);
                if (marker.lookingAt()) {
                    normalized = trimWhitespace(normalized.substring(marker.end()));
                    changed = true;
                }
            }
        }
        return normalized;
    }

    private static boolean sharesWord(String output, String original) {
        Set<String> originalWords = words(original);
        if (originalWords.isEmpty()) {
            return false;
        }
        for (String word : words(output)) {
            if (originalWords.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> words(String text) {
        Set<String> result = new HashSet<String>();
        if (text == null) {
            return result;
        }
        for (String token : WORD_SPLIT_PATTERN.split(text.toLowerCase(Locale.ROOT))) {
            if (!token.isEmpty()) {
                result.add(token);
            }
        }
        return result;
    }

    private static String trimWhitespace(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int start = 0;
        int end = value.length();
        while (start < end && isTrimmable(value.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmable(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isTrimmable(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\ufeff';
    }
}
