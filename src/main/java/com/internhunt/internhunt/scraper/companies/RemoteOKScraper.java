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
 * Scrapes RemoteOK's official public JSON API (https://remoteok.com/api) —
 * a well-established, no-auth, CORS-enabled feed of remote job listings
 * covering mostly software/tech roles worldwide, including plenty of remote
 * positions open to India-based candidates.
 *
 * Response shape: a JSON array whose first element is a disclaimer/legal
 * object (no "id" field — used to detect and skip it), followed by job
 * objects: { id, slug, company, position, tags: [...], location,
 * salary_min, salary_max, description, url, apply_url, date, epoch }.
 *
 * RemoteOK asks API consumers to identify themselves with a descriptive
 * User-Agent rather than a generic browser string — requests without one
 * are more likely to get rate-limited.
 */
@Component
public class RemoteOKScraper implements JobScraper
{
    private static final String API_URL = "https://remoteok.com/api";
    private static final String USER_AGENT = "InternHunt-JobAggregator/1.0 (+https://github.com/internhunt)";

    private Source source;
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void setSource(Source source) { this.source = source; }

    @Override
    public String getSourceName() { return "remoteok"; }

    @Override
    public List<JobListing> scrape()
    {
        List<JobListing> jobs = new ArrayList<>();
        try
        {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(API_URL))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200)
            {
                System.err.println("[remoteok] HTTP " + response.statusCode());
                return jobs;
            }

            JsonNode root = mapper.readTree(response.body());
            if (!root.isArray()) return jobs;

            for (JsonNode node : root)
            {
                // The first array element is a legal disclaimer object with
                // no "id" field — skip anything that isn't a real listing.
                if (!node.has("id") || !node.has("position")) continue;

                JobListing job = parseJob(node);
                if (job != null) jobs.add(job);
            }

            System.out.println("[remoteok] " + jobs.size() + " jobs");
        }
        catch (Exception e)
        {
            System.err.println("[remoteok] Error: " + e.getMessage());
        }
        return jobs;
    }

    private JobListing parseJob(JsonNode node)
    {
        try
        {
            String title = text(node, "position");
            if (title == null || title.isBlank()) return null;

            String applyUrl = text(node, "apply_url");
            String url = text(node, "url");
            String sourceUrl = (applyUrl != null && !applyUrl.isBlank()) ? applyUrl
                              : (url != null ? (url.startsWith("http") ? url : "https://remoteok.com" + url) : null);
            if (sourceUrl == null || sourceUrl.isBlank()) return null;

            String company = text(node, "company");
            if (company == null || company.isBlank()) company = "Unknown";

            String location = text(node, "location");
            if (location == null || location.isBlank()) location = "Remote";

            String stipend = null;
            JsonNode salMin = node.get("salary_min");
            JsonNode salMax = node.get("salary_max");
            if (salMin != null && salMax != null && salMin.asLong(0) > 0 && salMax.asLong(0) > 0)
            {
                stipend = "$" + salMin.asLong() + " - $" + salMax.asLong() + "/year";
            }

            String description = text(node, "description");
            if (description != null)
            {
                description = Jsoup.parse(description).text();
                if (description.length() > 4000) description = description.substring(0, 4000) + "...";
            }

            // RemoteOK is almost entirely full-time remote roles; internships
            // are rare but do appear — check the title like the other scrapers.
            JobListing.ListingType type = TextNormalizer.isInternship(title)
                    ? JobListing.ListingType.internship
                    : JobListing.ListingType.full_time;

            LocalDateTime postedAt = null;
            JsonNode epoch = node.get("epoch");
            if (epoch != null && epoch.asLong(0) > 0)
            {
                postedAt = LocalDateTime.ofInstant(Instant.ofEpochSecond(epoch.asLong()), ZoneOffset.UTC);
            }

            JobListing job = new JobListing();
            job.setJobTitle(truncate(title, 200));
            job.setCompanyName(truncate(company, 200));
            job.setSourceUrl(truncate(sourceUrl, 500));
            job.setSource(source);
            job.setLocation(truncate(location, 200));
            job.setIsRemote(true); // RemoteOK is remote-only by definition
            job.setStipend(stipend);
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
