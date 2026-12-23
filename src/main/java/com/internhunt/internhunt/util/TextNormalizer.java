package com.internhunt.internhunt.util;

/**
 * Builds the cross-source dedup key used to recognize "same listing,
 * different source" — e.g. the same internship posted on a company's own
 * careers page, on Unstop, and on Internshala, each under a different URL.
 *
 * Deliberately simple for v1: lowercase, strip everything but letters and
 * digits, collapse whitespace. Two titles that differ only in casing,
 * punctuation, or spacing ("Software Engineer Intern" vs
 * "Software  Engineer, Intern") will match; titles that differ in wording
 * ("SWE Intern" vs "Software Engineer Intern") will not. That's an
 * intentional trade-off — fuzzy/similarity matching risks silently merging
 * two genuinely different roles, which is worse than showing an occasional
 * duplicate.
 */
public final class TextNormalizer
{
    // Whole words only: "Internal Audit" and "International Sales" are not internships
    private static final java.util.regex.Pattern INTERN =
            java.util.regex.Pattern.compile("(?i)\\bintern(s|ship|ships)?\\b");

    public static boolean isInternship(String text)
    {
        return text != null && INTERN.matcher(text).find();
    }

    private TextNormalizer() {}

    public static String normalize(String s)
    {
        if (s == null) return "";
        return s.toLowerCase()
                .replaceAll("[^a-z0-9]+", " ")
                .trim()
                .replaceAll(" +", " ");
    }

    public static String dedupKey(String companyName, String jobTitle)
    {
        return normalize(companyName) + "|" + normalize(jobTitle);
    }
}
