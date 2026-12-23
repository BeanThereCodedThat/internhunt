package com.internhunt.internhunt.scraper.companies;

import com.internhunt.internhunt.util.TextNormalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.scraper.base.JobScraper;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * Scrapes Arbeitnow's official public Job Board API
 * (https://arbeitnow.com/api/job-board-api) — a free, no-auth JSON API
 * (confirmed straight from Arbeitnow's own creator's blog post) that
 * aggregates postings from various ATS platforms, with good coverage of
 * remote-friendly tech roles and an explicit `remote` boolean field, which
 * is more reliable than inferring remote status from free-text location.
 *
 * Response shape: { "data": [ { "slug", "company_name", "title",
 *   "description" (HTML), "remote": bool, "url", "tags": [...],
 *   "job_types": [...], "location", "created_at" (unix epoch seconds) } ],
 *   "links": { "next": "..." }, "meta": { "current_page", "last_page" } }
 * Paginated via ?page=N, ~100 results per page.
 */
@Component
public class ArbeitnowScraper implements JobScraper
{
    private static final String API_URL = "https://arbeitnow.com/api/job-board-api";
    private static final int MAX_PAGES = 3;

    private Source source;
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void setSource(Source source) { this.source = source; }

    @Override
    public String getSourceName() { return "arbeitnow"; }

    @Override
    public List<JobListing> scrape()
    {
        List<JobListing> jobs = new ArrayList<>();
        HttpClient client = HttpClient.newHttpClient();

        for (int page = 1; page <= MAX_PAGES; page++)
        {
            try
            {
                String url = API_URL + "?page=" + page;
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("Accept", "application/json")
                        .header("User-Agent", "InternHunt-JobAggregator/1.0")
                        .GET()
                        .build();

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200)
                {
                    System.err.println("[arbeitnow] HTTP " + response.statusCode() + " on page " + page);
                    break;
                }

                JsonNode root = mapper.readTree(response.body());
                JsonNode data = root.get("data");
                if (data == null || !data.isArray() || data.isEmpty())
                {
                    break;
                }

                int pageCount = 0;
                for (JsonNode node : data)
                {
                    JobListing job = parseJob(node);
                    if (job != null) { jobs.add(job); pageCount++; }
                }
                System.out.println("[arbeitnow] page " + page + ": " + pageCount + " listings");

                // Stop once we've paged past the API's own reported last page.
                JsonNode meta = root.get("meta");
                if (meta != null && meta.has("current_page") && meta.has("last_page")
                        && meta.get("current_page").asInt() >= meta.get("last_page").asInt())
                {
                    break;
                }

                Thread.sleep(500);
            }
            catch (Exception e)
            {
                System.err.println("[arbeitnow] Error on page " + page + ": " + e.getMessage());
                break;
            }
        }

        System.out.println("[arbeitnow] Total: " + jobs.size());
        return jobs;
    }

    private JobListing parseJob(JsonNode node)
    {
        try
        {
            String title = text(node, "title");
            if (title == null || title.isBlank()) return null;

            String url = text(node, "url");
            if (url == null || url.isBlank()) return null;

            String company = text(node, "company_name");
            if (company == null || company.isBlank()) company = "Unknown";

            String location = text(node, "location");
            if (location == null || location.isBlank()) location = "See listing";

            boolean isRemote = node.has("remote") && node.get("remote").asBoolean(false);

            String description = text(node, "description");
            if (description != null)
            {
                description = Jsoup.parse(description).text();
                if (description.length() > 4000) description = description.substring(0, 4000) + "...";
            }

            // job_types is an array like ["Full time"] / ["Internship"] /
            // ["Contract"] — more reliable than guessing from the title alone,
            // but fall back to the title check if it's missing/empty.
            boolean typeArrayIndicatesIntern = false;
            JsonNode jobTypes = node.get("job_types");
            if (jobTypes != null && jobTypes.isArray())
            {
                for (JsonNode jt : jobTypes)
                {
                    if (TextNormalizer.isInternship(jt.asText(""))) typeArrayIndicatesIntern = true;
                }
            }
            JobListing.ListingType type = (typeArrayIndicatesIntern || TextNormalizer.isInternship(title))
                    ? JobListing.ListingType.internship
                    : JobListing.ListingType.full_time;

            LocalDateTime postedAt = null;
            JsonNode createdAt = node.get("created_at");
            if (createdAt != null && createdAt.asLong(0) > 0)
            {
                postedAt = LocalDateTime.ofInstant(Instant.ofEpochSecond(createdAt.asLong()), ZoneOffset.UTC);
            }

            JobListing job = new JobListing();
            job.setJobTitle(truncate(title, 200));
            job.setCompanyName(truncate(company, 200));
            job.setSourceUrl(truncate(url, 500));
            job.setSource(source);
            job.setLocation(truncate(location, 200));
            job.setIsRemote(isRemote);
            job.setDescription(description);
            job.setListingType(type);
            job.setStatus(JobListing.Status.ACTIVE);
            if (postedAt != null) job.setPostedAt(postedAt);

            return job;
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private String text(JsonNode node, String field)
    {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asText();
    }

    private String truncate(String s, int max)
    {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
