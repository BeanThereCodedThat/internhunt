package com.internhunt.internhunt.scraper.companies;

import com.internhunt.internhunt.util.TextNormalizer;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.scraper.base.JobScraper;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import java.net.URL;
import java.net.URLConnection;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Scrapes We Work Remotely's official public per-category RSS feeds — one
 * of the largest, longest-running remote job boards. Entry titles follow
 * WWR's well-known "Company Name: Job Title" convention, so we split on the
 * first colon rather than treating the whole title as the job title.
 */
@Component
public class WeWorkRemotelyScraper implements JobScraper
{
    // A handful of categories most relevant to a tech/internship audience —
    // WWR also has sales/marketing/finance/etc. feeds, deliberately left out
    // to keep this source focused rather than duplicating Arbeitnow/RemoteOK's
    // broader non-tech coverage.
    private static final String[] FEEDS = {
        "https://weworkremotely.com/categories/remote-full-stack-programming-jobs.rss",
        "https://weworkremotely.com/categories/remote-back-end-programming-jobs.rss",
        "https://weworkremotely.com/categories/remote-front-end-programming-jobs.rss",
        "https://weworkremotely.com/categories/remote-devops-sysadmin-jobs.rss",
        "https://weworkremotely.com/categories/remote-product-jobs.rss",
        "https://weworkremotely.com/categories/remote-design-jobs.rss",
    };

    private Source source;

    @Override
    public void setSource(Source source) { this.source = source; }

    @Override
    public String getSourceName() { return "weworkremotely"; }

    @Override
    public List<JobListing> scrape()
    {
        List<JobListing> jobs = new ArrayList<>();

        for (String feedUrl : FEEDS)
        {
            try
            {
                URL url = new URL(feedUrl);
                URLConnection connection = url.openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                      + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");

                SyndFeedInput input = new SyndFeedInput();
                SyndFeed feed;
                try (XmlReader reader = new XmlReader(connection))
                {
                    feed = input.build(reader);
                }

                int count = 0;
                for (SyndEntry entry : feed.getEntries())
                {
                    JobListing job = parseEntry(entry);
                    if (job != null) { jobs.add(job); count++; }
                }
                System.out.println("[weworkremotely] " + feedUrl.substring(feedUrl.lastIndexOf('/') + 1) + ": " + count);

                Thread.sleep(400);
            }
            catch (Exception e)
            {
                System.err.println("[weworkremotely] Failed on " + feedUrl + ": " + e.getMessage());
            }
        }

        System.out.println("[weworkremotely] Total: " + jobs.size());
        return jobs;
    }

    private JobListing parseEntry(SyndEntry entry)
    {
        String rawTitle = entry.getTitle();
        String link = entry.getLink();
        if (rawTitle == null || rawTitle.isBlank() || link == null || link.isBlank()) return null;

        // WWR titles are "Company Name: Job Title" — split on the first colon.
        String company, title;
        int colonIdx = rawTitle.indexOf(':');
        if (colonIdx > 0 && colonIdx < rawTitle.length() - 1)
        {
            company = rawTitle.substring(0, colonIdx).trim();
            title = rawTitle.substring(colonIdx + 1).trim();
        }
        else
        {
            company = "Unknown";
            title = rawTitle.trim();
        }

        String summary = entry.getDescription() != null ? entry.getDescription().getValue() : null;
        String description = summary != null ? Jsoup.parse(summary).text() : null;
        if (description != null && description.length() > 4000) description = description.substring(0, 4000) + "...";

        JobListing job = new JobListing();
        job.setJobTitle(truncate(title, 200));
        job.setCompanyName(truncate(company, 200));
        job.setSourceUrl(truncate(link, 500));
        job.setSource(source);
        job.setLocation("Remote");
        job.setIsRemote(true); // every WWR listing is remote by definition
        job.setDescription(description);
        job.setListingType(TextNormalizer.isInternship(title)
                ? JobListing.ListingType.internship
                : JobListing.ListingType.full_time);
        job.setStatus(JobListing.Status.ACTIVE);

        if (entry.getPublishedDate() != null)
        {
            job.setPostedAt(LocalDateTime.ofInstant(
                    entry.getPublishedDate().toInstant(), java.time.ZoneOffset.UTC));
        }

        return job;
    }

    private String truncate(String s, int max)
    {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
