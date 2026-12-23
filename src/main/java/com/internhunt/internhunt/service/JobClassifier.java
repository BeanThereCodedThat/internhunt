package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.JobListing;

import java.util.Set;

/**
 * Derives two filter-relevant classifications from a scraped job's raw text
 * fields, since none of the source sites expose these as clean structured
 * data:
 *
 *  - Paid / Unpaid (isPaid): based on the free-text `stipend` field.
 *  - Tech / Non-tech (category): keyword-matched from title + description.
 *
 * Both intentionally support an "unknown" state (null / UNSPECIFIED) rather
 * than forcing a guess when there's no real signal — showing "unspecified"
 * in a filter is honest; silently mislabeling a listing is not.
 */
public final class JobClassifier
{
    private JobClassifier() {}

    private static final Set<String> UNPAID_SIGNALS = Set.of(
            "unpaid", "no stipend", "without stipend", "non-paid", "non paid",
            "voluntary", "volunteer basis", "₹0", "rs. 0", "rs 0"
    );

    /**
     * @return true if the listing appears to pay a stipend/salary,
     *         false if it's explicitly flagged unpaid,
     *         null if there's no stipend information to go on at all.
     */
    public static Boolean classifyPaid(String stipend)
    {
        if (stipend == null || stipend.isBlank()) return null;

        String s = stipend.toLowerCase().trim();
        for (String signal : UNPAID_SIGNALS)
        {
            if (s.contains(signal)) return false;
        }
        // Any other non-blank stipend text (a number, a range, "Negotiable",
        // "Performance-based", etc.) is treated as paid — it's evidence pay
        // exists, even if the exact amount isn't pinned down.
        return true;
    }

    private static final Set<String> TECH_KEYWORDS = Set.of(
            "software", "developer", "engineer", "engineering", "sde", "sde1", "sde2", "sde3",
            "backend", "back-end", "frontend", "front-end", "full stack", "fullstack", "full-stack",
            "data scientist", "data analyst", "data engineer", "machine learning", "deep learning",
            "artificial intelligence", " ai ", "ml engineer", "devops", "site reliability", "sre",
            "cloud engineer", "qa engineer", "test engineer", "sdet", "quality assurance",
            "mobile developer", "android developer", "ios developer", "web developer",
            "programmer", "coding", "it support", "it intern", "cybersecurity", "security engineer",
            "database administrator", "dba", "sql developer", "python developer", "java developer",
            "javascript developer", "react developer", "node developer", "computer science",
            "cs intern", "tech intern", "product engineer", "systems engineer", "network engineer",
            "blockchain", "embedded systems", "firmware", "game developer", "ar/vr", "ui engineer",
            "solutions architect", "technical architect", "platform engineer", "infrastructure engineer"
    );

    private static final Set<String> NON_TECH_KEYWORDS = Set.of(
            "marketing intern", "digital marketing", "sales intern", "sales executive",
            "human resources", "hr intern", "hr executive", "recruiter", "recruitment",
            "finance intern", "accounting", "accountant", "content writer", "content writing",
            "copywriter", "operations intern", "operations executive", "business development",
            "bd intern", "legal intern", "law intern", "paralegal", "graphic design intern",
            "social media intern", "social media manager", "customer support", "customer service",
            "office assistant", "administrative assistant", "journalism", "teaching assistant",
            "tutor", "event management", "public relations", "pr intern", "brand management",
            "market research", "psychology intern", "counsellor", "counselor"
    );

    /**
     * Classifies a listing as TECH, NON_TECH, or UNSPECIFIED based on
     * keyword signals in the title and description. Title matches are
     * checked first and take priority (titles are cleaner signal than
     * free-text descriptions, which can mention unrelated technologies in
     * passing — e.g. a marketing role that mentions "our engineering team").
     */
    public static JobListing.Category classifyCategory(String title, String description)
    {
        String t = title == null ? "" : title.toLowerCase();

        boolean titleTech = TECH_KEYWORDS.stream().anyMatch(t::contains);
        boolean titleNonTech = NON_TECH_KEYWORDS.stream().anyMatch(t::contains);

        if (titleTech && !titleNonTech) return JobListing.Category.TECH;
        if (titleNonTech && !titleTech) return JobListing.Category.NON_TECH;

        // Title was ambiguous or silent — fall back to the description, but
        // only trust it when it's one-sided too.
        String d = description == null ? "" : description.toLowerCase();
        boolean descTech = TECH_KEYWORDS.stream().anyMatch(d::contains);
        boolean descNonTech = NON_TECH_KEYWORDS.stream().anyMatch(d::contains);

        if (descTech && !descNonTech) return JobListing.Category.TECH;
        if (descNonTech && !descTech) return JobListing.Category.NON_TECH;

        return JobListing.Category.UNSPECIFIED;
    }
}
