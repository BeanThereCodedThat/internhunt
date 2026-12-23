package com.internhunt.internhunt.scraper.companies;

import com.internhunt.internhunt.util.TextNormalizer;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.scraper.base.JobScraper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

@Component
public class HackerNewsScraper implements JobScraper
{
    // FIX: was a hardcoded static final thread ID that went stale every month
    //      (HN's "Who is Hiring?" thread is a new story each month, posted by
    //      user "whoishiring"). This property is now only a last-resort
    //      fallback for when the dynamic lookup below fails — the scraper
    //      looks up the current month's thread automatically via HN's
    //      Algolia search API instead of trusting a hardcoded/configured ID.
    @Value("${scraper.hackernews.thread-id:47975571}")
    private String fallbackThreadId;

    private static final String ALGOLIA_WHOISHIRING_URL =
            "https://hn.algolia.com/api/v1/search_by_date?tags=story,author_whoishiring&hitsPerPage=5";

    private static final int MAX_PAGES = 5;

    private static final Pattern ROLE = Pattern.compile(
            "(?i)\\b(engineers?|developers?|scientists?|designers?|managers?|analysts?|architects?|interns?|sre|devops|founding|roles)\\b");
    private static final Pattern PLACE = Pattern.compile(
            "(?i)\\b(remote|onsite|on-site|hybrid|usa?|uk|eu|europe|canada|india|nyc|new york|san francisco|sf|london|berlin|boston|seattle|austin|toronto|bangalore|bengaluru)\\b");

    private Source source;
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void setSource(Source source) { this.source = source; }

    @Override
    public String getSourceName() { return "hackernews"; }

    @Override
    public List<JobListing> scrape()
    {
        List<JobListing> jobs = new ArrayList<>();
        String threadId = resolveCurrentThreadId();
        String baseUrl = "https://news.ycombinator.com/item?id=" + threadId;

        for (int page = 1; page <= MAX_PAGES; page++)
        {
            try
            {
                String url = page == 1 ? baseUrl : baseUrl + "&p=" + page;
                System.out.println("Fetching HN page " + page + ": " + url);

                Document doc = Jsoup.connect(url)
                        .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                        .timeout(15000)
                        .get();

                Elements allComments = doc.select("tr.athing.comtr");
                int pageJobs = 0;

                for (Element comment : allComments)
                {
                    Element indentTd = comment.selectFirst("td.ind");
                    if (indentTd == null) continue;
                    if (!"0".equals(indentTd.attr("indent"))) continue;

                    String commentId = comment.attr("id");
                    Element textEl   = comment.selectFirst(".commtext");
                    if (textEl == null) continue;

                    String fullText = textEl.text().trim();
                    // text() drops line breaks, so take the header (the part before the first <p>) separately
                    Element headerEl = textEl.clone();
                    headerEl.select("p, pre, .reply").remove();
                    String header = headerEl.text().trim();
                    if (fullText.isEmpty()) continue;

                    JobListing job = parseComment(header.isEmpty() ? fullText : header, fullText, commentId);
                    if (job != null)
                    {
                        jobs.add(job);
                        pageJobs++;
                    }
                }

                System.out.println("Page " + page + ": parsed " + pageJobs + " jobs");

                Element moreLink = doc.selectFirst("a.morelink");
                if (moreLink == null) break;

                Thread.sleep(1000);
            }
            catch (Exception e)
            {
                System.err.println("Error on HN page " + page + ": " + e.getMessage());
                break;
            }
        }

        System.out.println("Total HN jobs scraped: " + jobs.size());
        return jobs;
    }

    /**
     * Finds the current "Ask HN: Who is hiring?" thread ID via HN's Algolia
     * search API (queries stories authored by "whoishiring", newest first).
     * The monthly title also often includes a "(April 2026)"-style suffix,
     * but we don't need to parse that — we just take the most recent story
     * from that author. Falls back to the configured/default thread ID if
     * the lookup fails for any reason (network error, unexpected response).
     */
    private String resolveCurrentThreadId()
    {
        try
        {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ALGOLIA_WHOISHIRING_URL))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200)
            {
                System.err.println("[hackernews] Algolia lookup HTTP " + response.statusCode()
                        + " — falling back to configured thread " + fallbackThreadId);
                return fallbackThreadId;
            }

            JsonNode root = mapper.readTree(response.body());
            JsonNode hits = root.get("hits");
            if (hits == null || !hits.isArray() || hits.isEmpty())
            {
                System.err.println("[hackernews] Algolia lookup returned no hits — falling back to " + fallbackThreadId);
                return fallbackThreadId;
            }

            for (JsonNode hit : hits)
            {
                String title = hit.has("title") ? hit.get("title").asText("") : "";
                if (title.toLowerCase().contains("who is hiring") && hit.has("objectID"))
                {
                    String id = hit.get("objectID").asText();
                    System.out.println("[hackernews] Resolved current thread: " + id + " (\"" + title + "\")");
                    return id;
                }
            }

            // No exact title match — use the newest hit from this author regardless.
            String id = hits.get(0).get("objectID").asText();
            System.out.println("[hackernews] Using most recent whoishiring story: " + id);
            return id;
        }
        catch (Exception e)
        {
            System.err.println("[hackernews] Algolia lookup failed (" + e.getMessage()
                    + ") — falling back to configured thread " + fallbackThreadId);
            return fallbackThreadId;
        }
    }

    private JobListing parseComment(String firstLine, String text, String commentId)
    {
        try
        {
            String sourceUrl = "https://news.ycombinator.com/item?id=" + commentId;

            String  company   = "Unknown";
            String  jobTitle  = firstLine;
            String  location  = "Unknown";
            boolean isRemote  = false;

            if (firstLine.contains("|"))
            {
                String[] parts = firstLine.split("\\|");
                // Posters don't agree on field order, so go by content.
                int roleAt = -1;
                for (int i = 0; i < parts.length && roleAt < 0; i++)
                    if (ROLE.matcher(parts[i]).find()) roleAt = i;

                int companyAt = roleAt == 0 && parts.length > 1 ? 1 : 0;
                company = parts[companyAt].trim()
                        .replaceAll("(?i)\\s*\\(hiring\\).*", "")
                        .replaceAll("(?i)\\s*is hiring.*", "")
                        .replaceAll("\\s*\\(?https?://[^\\s)]+\\)?", "")
                        .trim();

                jobTitle = roleAt >= 0 ? parts[roleAt].trim() : "Multiple roles";

                for (int i = 1; i < parts.length; i++)
                {
                    String part = parts[i].toLowerCase();
                    if (part.contains("remote"))                                isRemote = true;
                    if (part.contains("onsite") || part.contains("hybrid"))    isRemote = false;
                }

                for (int i = 0; i < parts.length; i++)
                {
                    if (i != companyAt && i != roleAt && PLACE.matcher(parts[i]).find())
                    {
                        location = parts[i].trim();
                        break;
                    }
                }
            }
            else
            {
                company  = firstLine.length() > 60 ? firstLine.substring(0, 60) + "..." : firstLine;
                jobTitle = "Software Engineer";
            }

            String lowerText = text.toLowerCase();
            if (lowerText.contains("remote") || lowerText.contains("work from home")) isRemote = true;

            String description = text.length() > 5000 ? text.substring(0, 5000) + "..." : text;

            if (company.isEmpty() || company.length() > 200) return null;

            JobListing job = new JobListing();
            job.setJobTitle(jobTitle.length()  > 200 ? jobTitle.substring(0, 200)   : jobTitle);
            job.setCompanyName(company);
            job.setSourceUrl(sourceUrl);
            job.setSource(source);
            job.setDescription(description);
            job.setLocation(location.length() > 200 ? location.substring(0, 200) : location);
            job.setIsRemote(isRemote);
            job.setStipend(null);
            // FIX: "Who is Hiring" threads mix internships in among full-time
            // roles — hardcoding full_time mislabeled every internship posting.
            job.setListingType(TextNormalizer.isInternship(text)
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
}