package com.internhunt.internhunt.scraper.companies;

import com.internhunt.internhunt.util.TextNormalizer;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.scraper.base.JobScraper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scrapes Wellfound (formerly AngelList Talent) for startup internships in India.
 *
 * FIX: the old implementation called an undocumented REST endpoint
 * (`/api/v1/listings/search`) that no longer exists — Wellfound has since
 * moved fully to a Next.js front end protected by DataDome + Cloudflare bot
 * detection, and that endpoint now 404s / gets blocked outright for every
 * request, so this scraper always returned zero results.
 *
 * There is no plain-HTTP JSON API left to call. The current, documented way
 * community scrapers pull Wellfound listings without a headless browser is
 * to fetch the public search page's HTML and read the job data back out of
 * the embedded `<script id="__NEXT_DATA__">` blob that Next.js serializes
 * into every server-rendered page — the same general technique this codebase
 * already uses for Indeed's `window._initialData`. This still gets blocked
 * if DataDome flags the request, in which case we log clearly and return an
 * empty list rather than silently pretending nothing is wrong; Wellfound
 * simply is not reliably scrapable with a bare HTTP client at the moment.
 */
@Component
public class WellfoundScraper implements JobScraper
{
    private static final String SEARCH_URL = "https://wellfound.com/role/r/software-engineer?locationJp=india";

    private Source source;

    @Override
    public void setSource(Source source) { this.source = source; }

    @Override
    public String getSourceName() { return "wellfound"; }

    @Override
    public List<JobListing> scrape()
    {
        List<JobListing> jobs = new ArrayList<>();

        try
        {
            Document doc = Jsoup.connect(SEARCH_URL)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                             + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .timeout(20000)
                    .get();

            String html = doc.html();
            String nextData = extractNextData(html);

            if (nextData == null)
            {
                System.err.println("[wellfound] __NEXT_DATA__ blob not found — Wellfound's "
                        + "DataDome/Cloudflare protection likely blocked this request or the "
                        + "page structure changed. Skipping this source for this run.");
                return jobs;
            }

            jobs = parseListingsFromNextData(nextData);
            System.out.println("[wellfound] Total scraped: " + jobs.size());
        }
        catch (Exception e)
        {
            System.err.println("[wellfound] Error: " + e.getMessage()
                    + " — Wellfound frequently blocks non-browser requests; this source may "
                    + "require a headless-browser based scraper to work reliably.");
        }

        return jobs;
    }

    private String extractNextData(String html)
    {
        Matcher m = Pattern.compile(
                "<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>",
                Pattern.DOTALL).matcher(html);
        if (!m.find()) return null;
        return m.group(1);
    }

    /**
     * Walks the __NEXT_DATA__ JSON looking for job-listing-shaped objects
     * (identified by the presence of both a "title" and a "slug"/"jobListingSlug"
     * field alongside a startup/company object) rather than depending on the
     * exact Apollo cache key layout, which changes across deploys.
     */
    private List<JobListing> parseListingsFromNextData(String json)
    {
        List<JobListing> jobs = new ArrayList<>();
        int i = 0;
        while (i < json.length())
        {
            int titleIdx = json.indexOf("\"title\":\"", i);
            if (titleIdx == -1) break;

            // Find the enclosing object for this "title" occurrence.
            int objStart = json.lastIndexOf('{', titleIdx);
            if (objStart == -1) { i = titleIdx + 9; continue; }
            int objEnd = findMatchingBrace(json, objStart);
            if (objEnd == -1) { i = titleIdx + 9; continue; }

            String obj = json.substring(objStart, objEnd + 1);
            JobListing job = parseJobObject(obj);
            if (job != null) jobs.add(job);

            i = objEnd + 1;
        }
        return jobs;
    }

    private int findMatchingBrace(String json, int openIdx)
    {
        int depth = 0;
        boolean inStr = false, esc = false;
        for (int i = openIdx; i < json.length(); i++)
        {
            char c = json.charAt(i);
            if (esc) { esc = false; continue; }
            if (c == '\\' && inStr) { esc = true; continue; }
            if (c == '"') { inStr = !inStr; continue; }
            if (inStr) continue;
            if (c == '{') depth++;
            else if (c == '}') { depth--; if (depth == 0) return i; }
        }
        return -1;
    }

    private JobListing parseJobObject(String obj)
    {
        try
        {
            String title = extractString(obj, "\"title\":\"");
            if (title == null || title.isEmpty()) return null;

            String slug = extractString(obj, "\"slug\":\"");
            if (slug == null) slug = extractString(obj, "\"jobListingSlug\":\"");
            String id = extractRaw(obj, "\"id\":");

            String sourceUrl;
            if (slug != null && !slug.isEmpty())
                sourceUrl = "https://wellfound.com/jobs/" + slug;
            else if (id != null && !id.trim().isEmpty() && id.trim().matches("\\d+"))
                sourceUrl = "https://wellfound.com/jobs?listing=" + id.trim();
            else
                return null; // not enough to build a valid link — likely not a job object at all

            String company = extractNestedString(obj, "\"startup\"", "\"name\":\"");
            if (company == null || company.isEmpty())
                company = extractNestedString(obj, "\"company\"", "\"name\":\"");
            if (company == null || company.isEmpty()) company = "Unknown";

            String location = extractString(obj, "\"locationNames\":\"");
            if (location == null || location.isEmpty())
                location = extractString(obj, "\"primary_location\":\"");
            if (location == null || location.isEmpty()) location = "India";

            boolean isRemote = location.toLowerCase().contains("remote");

            String description = extractString(obj, "\"description\":\"");
            if (description != null)
            {
                description = description.replace("\\n", " ").replace("\\\"", "\"")
                        .replaceAll("<[^>]+>", "").trim();
                if (description.length() > 5000) description = description.substring(0, 5000);
            }

            JobListing job = new JobListing();
            job.setJobTitle(title.length() > 200 ? title.substring(0, 200) : title);
            job.setCompanyName(company.length() > 200 ? company.substring(0, 200) : company);
            job.setSourceUrl(sourceUrl.length() > 500 ? sourceUrl.substring(0, 500) : sourceUrl);
            job.setSource(source);
            job.setDescription(description);
            job.setLocation(location.length() > 200 ? location.substring(0, 200) : location);
            job.setIsRemote(isRemote);
            // FIX: the Wellfound search URL targets general "software-engineer"
            // roles, not an internship-scoped search — every result was being
            // hardcoded as `internship`, mislabeling full-time roles. Classify
            // from the actual title instead, same as the other scrapers.
            job.setListingType(TextNormalizer.isInternship(title)
                    ? JobListing.ListingType.internship
                    : JobListing.ListingType.full_time);
            job.setStatus(JobListing.Status.ACTIVE);

            return job;
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private String extractString(String json, String key)
    {
        int start = json.indexOf(key);
        if (start == -1) return null;
        start += key.length();
        StringBuilder sb = new StringBuilder();
        boolean escaped = false;
        for (int i = start; i < json.length(); i++)
        {
            char c = json.charAt(i);
            if (escaped) { sb.append(c); escaped = false; }
            else if (c == '\\') escaped = true;
            else if (c == '"') break;
            else sb.append(c);
        }
        return sb.toString();
    }

    private String extractRaw(String json, String key)
    {
        int start = json.indexOf(key);
        if (start == -1) return null;
        start += key.length();
        int end = start;
        while (end < json.length() && json.charAt(end) != ',' && json.charAt(end) != '}')
            end++;
        return json.substring(start, end).trim();
    }

    private String extractNestedString(String json, String section, String key)
    {
        int s = json.indexOf(section);
        if (s == -1) return null;
        int b = json.indexOf("{", s);
        if (b == -1) return null;
        int e = findMatchingBrace(json, b);
        if (e == -1) return null;
        return extractString(json.substring(b, e), key);
    }
}
