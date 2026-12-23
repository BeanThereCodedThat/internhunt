package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.ScraperLog;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.repository.ScraperLogRepository;
import com.internhunt.internhunt.repository.SourceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Scraper health visibility. Scrapers depend on other sites' HTML/JSON not
 * changing — when a target site changes its markup, the scraper doesn't
 * crash, it just quietly starts returning 0 results every run, which is
 * easy to miss without someone actively checking.
 *
 * Detection here is deliberately simple: a source is "unhealthy" if its
 * last CONSECUTIVE_QUIET_THRESHOLD runs were all either FAILED or found 0
 * jobs. No email/SMS alerting is wired up (there's no admin-role/contact
 * system yet — see the admin/moderation tooling item), so today this
 * surfaces two places: a clear WARN line in the server console right after
 * a run trips the threshold, and GET /api/scraper/health for the
 * ScraperPanel UI to show a warning badge per source.
 */
@Service
public class ScraperHealthService
{
    private static final int CONSECUTIVE_QUIET_THRESHOLD = 2;

    @Autowired private ScraperLogRepository scraperLogRepository;
    @Autowired private SourceRepository     sourceRepository;

    public record SourceHealth(
            String sourceName,
            boolean healthy,
            int consecutiveQuietRuns,
            Integer lastJobsFound,
            String lastStatus,
            String lastRunAt
    ) {}

    /** Called right after ScraperService logs a run — warns loudly in the console the moment a source trips the threshold. */
    public void checkAndWarn(Source source)
    {
        SourceHealth health = computeHealth(source);
        if (!health.healthy())
        {
            System.err.printf(
                "[SCRAPER HEALTH] ⚠ '%s' has returned 0 results or failed on its last %d runs — " +
                "the source may have changed its page structure and the scraper needs updating.%n",
                source.getName(), health.consecutiveQuietRuns());
        }
    }

    public List<SourceHealth> checkAll()
    {
        return sourceRepository.findAll().stream().map(this::computeHealth).toList();
    }

    private SourceHealth computeHealth(Source source)
    {
        List<ScraperLog> recent = scraperLogRepository.findTop5BySourceIdOrderByRunAtDesc(source.getId());

        if (recent.isEmpty())
        {
            return new SourceHealth(source.getName(), true, 0, null, null, null);
        }

        int consecutiveQuiet = 0;
        for (ScraperLog log : recent)
        {
            boolean quiet = log.getStatus() == ScraperLog.Status.FAILED
                    || (log.getJobsFound() != null && log.getJobsFound() == 0);
            if (!quiet) break;
            consecutiveQuiet++;
        }

        ScraperLog latest = recent.get(0);
        boolean healthy = consecutiveQuiet < CONSECUTIVE_QUIET_THRESHOLD;

        return new SourceHealth(
                source.getName(),
                healthy,
                consecutiveQuiet,
                latest.getJobsFound(),
                latest.getStatus() != null ? latest.getStatus().name() : null,
                latest.getRunAt() != null ? latest.getRunAt().toString() : null
        );
    }
}
