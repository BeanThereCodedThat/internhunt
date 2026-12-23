package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.JobListing;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Classifies a job's companyName into a reputation tier so well-known
 * companies' listings can be surfaced first — e.g. "Microsoft is a good
 * company, show its jobs on top."
 *
 * IMPORTANT: this is a curated, subjective, editable list — not an
 * objective ranking of company quality. It exists to answer "would a
 * student recognize and want to prioritize this name," not to make any
 * claim about which companies are actually better employers. Add or remove
 * names in TOP_TIER_COMPANIES below as you see fit; no other code needs to
 * change.
 *
 * Matching uses word-boundary regex (not plain substring) against a
 * normalized (lowercased, stripped of "(via X)" scraper-source
 * annotations) version of companyName. Plain substring matching would
 * false-positive on short names — e.g. "sap" inside "WhatsApp", "meta"
 * inside "Metabase", "ola" inside "Coca-Cola".
 */
public final class CompanyTierClassifier
{
    private CompanyTierClassifier() {}

    /**
     * Curated starting list: global big tech + a set of Indian tech
     * companies that are widely recognized/desirable for students. Edit
     * freely — this is deliberately just a plain set, not a database table,
     * so changing it is a one-line edit rather than a migration.
     */
    private static final Set<String> TOP_TIER_COMPANIES = Set.of(
            // Global big tech
            "google", "microsoft", "amazon", "meta", "facebook", "apple", "netflix",
            "nvidia", "openai", "anthropic", "adobe", "salesforce", "atlassian",
            "uber", "airbnb", "stripe", "linkedin", "oracle", "ibm", "intel", "sap",
            "goldman sachs", "morgan stanley", "walmart",

            // Indian tech companies widely recognized by students
            "flipkart", "razorpay", "cred", "zomato", "eternal", "groww", "postman",
            "swiggy", "phonepe", "paytm", "zoho", "freshworks", "browserstack",
            "meesho", "ola", "infosys", "tcs", "wipro", "accenture"
    );

    private static final Set<Pattern> TOP_TIER_PATTERNS = buildPatterns();

    public static JobListing.CompanyTier classify(String companyName)
    {
        if (companyName == null || companyName.isBlank())
            return JobListing.CompanyTier.STANDARD;

        String normalized = normalize(companyName);

        for (Pattern p : TOP_TIER_PATTERNS)
        {
            if (p.matcher(normalized).find())
                return JobListing.CompanyTier.TOP;
        }

        return JobListing.CompanyTier.STANDARD;
    }

    /**
     * Lowercases and strips the "(via X)" / "(formerly X)" style annotations
     * some scrapers append (see CompanyCareersScrapers), so "Zomato (via
     * SmartRecruiters)" normalizes to "zomato" for matching.
     */
    private static String normalize(String companyName)
    {
        String s = companyName.toLowerCase().trim();
        int parenIdx = s.indexOf('(');
        if (parenIdx > 0)
        {
            s = s.substring(0, parenIdx).trim();
        }
        return s;
    }

    private static Set<Pattern> buildPatterns()
    {
        Set<Pattern> patterns = new java.util.HashSet<>();
        for (String name : TOP_TIER_COMPANIES)
        {
            patterns.add(Pattern.compile("\\b" + Pattern.quote(name) + "\\b"));
        }
        return patterns;
    }
}
