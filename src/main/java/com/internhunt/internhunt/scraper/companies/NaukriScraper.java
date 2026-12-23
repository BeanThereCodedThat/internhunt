package com.internhunt.internhunt.scraper.companies;

import com.internhunt.internhunt.util.TextNormalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.scraper.base.JobScraper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Scrapes Naukri.com for internship / entry-level listings in India.
 *
 * FIX: Naukri's search pages (naukri.com/internship-jobs-in-india) are now a
 * client-side rendered SPA — the job cards (previously under
 * article.jobTuple / .jobTupleHeader) no longer exist in the static HTML that
 * Jsoup fetches, so the old scraper always returned zero results.
 *
 * Naukri's own frontend populates the page by calling an internal JSON API
 * (the same one the SPA itself uses), which requires no authentication —
 * only two custom headers ("appid" and "systemid") that identify the caller
 * as a naukri.com client. This scraper calls that API directly instead of
 * trying to parse HTML that no longer contains the data.
 *
 * API: GET https://www.naukri.com/jobapi/v3/search
 *      ?noOfResults=20&pageNo=N&keyword=internship&location=india
 *      &urlType=search_by_key_loc&searchType=adv
 * Response shape: { "jobDetails": [ { "title", "companyName", "jdURL",
 *      "jobId", "createdDate", "tagsAndSkills",
 *      "placeholders": [ { "type": "location"|"experience"|"salary", "label" } ] } ],
 *      "noOfJobs": <total> }
 */
@Component
public class NaukriScraper implements JobScraper
{
    private static final String API_URL = "https://www.naukri.com/jobapi/v3/search";
    private static final int MAX_PAGES = 5;
    private static final int PAGE_SIZE = 20;

    private static final String USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
          + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    private Source source;
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void setSource(Source source) { this.source = source; }

    @Override
    public String getSourceName() { return "naukri"; }

    @Override
    public List<JobListing> scrape()
    {
        List<JobListing> jobs = new ArrayList<>();
        HttpClient client = HttpClient.newHttpClient();

        int totalJobs = Integer.MAX_VALUE;

        for (int page = 1; page <= MAX_PAGES && jobs.size() < totalJobs; page++)
        {
            try
            {
                String url = API_URL
                        + "?noOfResults=" + PAGE_SIZE
                        + "&pageNo=" + page
                        + "&keyword=" + URLEncoder.encode("internship", StandardCharsets.UTF_8)
                        + "&location=" + URLEncoder.encode("india", StandardCharsets.UTF_8)
                        + "&urlType=search_by_key_loc"
                        + "&searchType=adv";

                System.out.println("[naukri] Fetching page " + page + ": " + url);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "application/json")
                        // Required by Naukri's API gateway to identify the caller
                        // as coming from naukri.com itself — without these two
                        // headers the API returns 403.
                        .header("appid", "109")
                        .header("systemid", "Naukri")
                        .header("Referer", "https://www.naukri.com/internship-jobs-in-india")
                        .GET()
                        .build();

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() != 200)
                {
                    System.err.println("[naukri] HTTP " + response.statusCode() + " on page " + page);
                    break;
                }

                JsonNode root = mapper.readTree(response.body());
                totalJobs = root.has("noOfJobs") ? root.get("noOfJobs").asInt(Integer.MAX_VALUE) : totalJobs;

                JsonNode jobDetails = root.get("jobDetails");
                if (jobDetails == null || !jobDetails.isArray() || jobDetails.isEmpty())
                {
                    System.out.println("[naukri] Page " + page + ": no more jobs");
                    break;
                }

                int pageCount = 0;
                for (JsonNode node : jobDetails)
                {
                    JobListing job = parseJobNode(node);
                    if (job != null) { jobs.add(job); pageCount++; }
                }
                System.out.println("[naukri] Page " + page + ": " + pageCount + " listings parsed");

                Thread.sleep(1200);
            }
            catch (Exception e)
            {
                System.err.println("[naukri] Error on page " + page + ": " + e.getMessage());
                break;
            }
        }

        System.out.println("[naukri] Total scraped: " + jobs.size());
        return jobs;
    }

    private JobListing parseJobNode(JsonNode node)
    {
        try
        {
            String title = textOrNull(node, "title");
            if (title == null || title.isBlank()) return null;

            String jdUrl = textOrNull(node, "jdURL");
            if (jdUrl == null || jdUrl.isBlank()) return null;
            String sourceUrl = jdUrl.startsWith("http") ? jdUrl : "https://www.naukri.com" + jdUrl;

            String company = textOrNull(node, "companyName");
            if (company == null || company.isBlank()) company = "Unknown";

            // Location / experience / salary are packed into a "placeholders" array
            // of { type, label } pairs rather than flat fields.
            String location = "India";
            String stipend = null;
            JsonNode placeholders = node.get("placeholders");
            if (placeholders != null && placeholders.isArray())
            {
                for (JsonNode ph : placeholders)
                {
                    String type = textOrNull(ph, "type");
                    String label = textOrNull(ph, "label");
                    if (label == null) continue;
                    if ("location".equals(type)) location = label;
                    else if ("salary".equals(type) && !"Not disclosed".equalsIgnoreCase(label)) stipend = label;
                }
            }

            boolean isRemote = location.toLowerCase().contains("remote")
                             || location.toLowerCase().contains("work from home")
                             || location.toLowerCase().contains("hybrid");

            String titleLower = title.toLowerCase();
            JobListing.ListingType type = TextNormalizer.isInternship(titleLower)
                    ? JobListing.ListingType.internship
                    : JobListing.ListingType.full_time;

            String description = textOrNull(node, "jobDescription");
            if (description != null)
            {
                description = org.jsoup.Jsoup.parse(description).text();
                if (description.length() > 5000) description = description.substring(0, 5000) + "...";
            }

            JobListing job = new JobListing();
            job.setJobTitle(title.length() > 200 ? title.substring(0, 200) : title);
            job.setCompanyName(company.length() > 200 ? company.substring(0, 200) : company);
            job.setSourceUrl(sourceUrl.length() > 500 ? sourceUrl.substring(0, 500) : sourceUrl);
            job.setSource(source);
            job.setLocation(location.length() > 200 ? location.substring(0, 200) : location);
            job.setIsRemote(isRemote);
            job.setStipend(stipend);
            job.setDescription(description);
            job.setListingType(type);
            job.setStatus(JobListing.Status.ACTIVE);

            return job;
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private String textOrNull(JsonNode node, String field)
    {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asText();
    }
}
