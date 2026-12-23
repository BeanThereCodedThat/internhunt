package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.JobSource;
import com.internhunt.internhunt.entity.ScraperLog;
import com.internhunt.internhunt.entity.Source;
import com.internhunt.internhunt.repository.JobSourceRepository;
import com.internhunt.internhunt.repository.ScraperLogRepository;
import com.internhunt.internhunt.repository.SourceRepository;
import com.internhunt.internhunt.scraper.base.JobScraper;
import com.internhunt.internhunt.scraper.companies.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ScraperService
{
    // ---- scrapers ----
    @Autowired private UnstopScraper          unstopScraper;
    @Autowired private InternshalaScraper      internshalaScraper;
    @Autowired private HackerNewsScraper       hackerNewsScraper;
    @Autowired private RedditScraper           redditScraper;
    @Autowired private CompanyCareersScrapers  companyCareersScrapers;
    @Autowired private LinkedInScraper         linkedInScraper;
    @Autowired private NaukriScraper           naukriScraper;
    @Autowired private IndeedScraper           indeedScraper;
    @Autowired private WellfoundScraper        wellfoundScraper;
    @Autowired private RssBlogScraper          rssBlogScraper;
    @Autowired private RemoteOKScraper         remoteOKScraper;
    @Autowired private ArbeitnowScraper        arbeitnowScraper;
    @Autowired private WeWorkRemotelyScraper   weWorkRemotelyScraper;

    @Autowired private JobListingService    jobListingService;
    @Autowired private SavedSearchService   savedSearchService;
    @Autowired private ScraperHealthService scraperHealthService;
    @Autowired private SourceRepository     sourceRepository;
    @Autowired private JobSourceRepository  jobSourceRepository;
    @Autowired private ScraperLogRepository scraperLogRepository;
    @Autowired private KeywordSkillExtractor skillExtractor;

    // Map scraper names to their instances
    private Map<String, JobScraper> scraperMap()
    {
        // Map.of() tops out at 10 key-value pairs — we're at exactly that limit,
        // so this uses Map.ofEntries() instead, which has no such ceiling.
        return Map.ofEntries(
            Map.entry("unstop",           unstopScraper),
            Map.entry("internshala",      internshalaScraper),
            Map.entry("hackernews",       hackerNewsScraper),
            Map.entry("reddit",           redditScraper),
            Map.entry("company_careers",  companyCareersScrapers),
            Map.entry("linkedin",         linkedInScraper),
            Map.entry("naukri",           naukriScraper),
            Map.entry("indeed",           indeedScraper),
            Map.entry("wellfound",        wellfoundScraper),
            Map.entry("rss_blogs",        rssBlogScraper),
            Map.entry("remoteok",         remoteOKScraper),
            Map.entry("arbeitnow",        arbeitnowScraper),
            Map.entry("weworkremotely",   weWorkRemotelyScraper)
        );
    }

    // ------------------------------------------------------------------ //
    //  Public API — all async so the HTTP response returns immediately     //
    // ------------------------------------------------------------------ //

    @Async
    public void runScraper(String sourceName)
    {
        JobScraper scraper = scraperMap().get(sourceName);
        if (scraper == null)
        {
            System.err.println("[scraper] Unknown source: " + sourceName);
            return;
        }
        runScraperInternal(sourceName, scraper);
    }

    /** Runs all active scrapers sequentially (used by the scheduler). */
    @Async
    public void runAllActive()
    {
        List<Source> activeSources = sourceRepository.findByIsActiveTrue();
        for (Source s : activeSources)
        {
            JobScraper scraper = scraperMap().get(s.getName());
            if (scraper != null) runScraperInternal(s.getName(), scraper);
        }
    }

    // Convenience individual methods (for ScraperController backward compat)
    @Async public void runUnstopScraper()         { runScraper("unstop");          }
    @Async public void runInternshalaScraper()    { runScraper("internshala");     }
    @Async public void runHackerNewsScraper()     { runScraper("hackernews");      }
    @Async public void runRedditScraper()         { runScraper("reddit");          }
    @Async public void runCompanyCareersScraper() { runScraper("company_careers"); }

    // ------------------------------------------------------------------ //
    //  Shared scraper engine                                               //
    // ------------------------------------------------------------------ //

    private void runScraperInternal(String sourceName, JobScraper scraper)
    {
        Optional<Source> sourceOpt = sourceRepository.findByName(sourceName);

        if (sourceOpt.isEmpty())
        {
            System.err.println("[" + sourceName + "] Source not found in DB. Run the seed SQL first.");
            return;
        }

        Source source = sourceOpt.get();
        ScraperLog log = new ScraperLog();
        log.setSource(source);

        try
        {
            scraper.setSource(source);
            List<JobListing> jobs = scraper.scrape();

            int saved = 0, skipped = 0, merged = 0;

            for (JobListing job : jobs)
            {
                try
                {
                    Optional<JobSource> existing = jobSourceRepository.findBySourceUrl(job.getSourceUrl());
                    if (existing.isPresent())
                    {
                        jobListingService.touchLastSeen(existing.get().getJob());
                        skipped++;
                        continue;
                    }

                    // Cross-source dedup: the same listing is often posted to
                    // several sources (a company's own careers page AND
                    // Unstop AND Internshala) under different URLs. If an
                    // ACTIVE listing already exists with the same normalized
                    // company+title, attach this source to it instead of
                    // creating a second card.
                    Optional<JobListing> duplicate = jobListingService
                            .findActiveDuplicate(job.getCompanyName(), job.getJobTitle());

                    JobListing savedJob;
                    if (duplicate.isPresent())
                    {
                        savedJob = jobListingService.touchLastSeen(duplicate.get());
                        merged++;
                    }
                    else
                    {
                        savedJob = jobListingService.createJobListing(job);
                        // Offline, keyword-based — no AI, no external calls. Fire-and-forget.
                        skillExtractor.extractSkillsForJob(savedJob);
                        // Alerts: only for genuinely new listings — a merge
                        // just means an existing listing was reposted
                        // somewhere else, which shouldn't re-notify anyone.
                        savedSearchService.checkAndNotify(savedJob);
                        saved++;
                    }

                    JobSource jobSource = new JobSource();
                    jobSource.setJob(savedJob);
                    jobSource.setSource(source);
                    jobSource.setSourceUrl(job.getSourceUrl());
                    jobSourceRepository.save(jobSource);
                }
                catch (Exception e)
                {
                    System.err.println("[" + sourceName + "] Failed to save job: " + e.getMessage());
                    skipped++;
                }
            }

            source.setLastScrapedAt(LocalDateTime.now());
            sourceRepository.save(source);

            log.setJobsFound(jobs.size());
            log.setJobsSaved(saved);
            log.setJobsSkipped(skipped);
            log.setStatus(ScraperLog.Status.SUCCESS);

            System.out.printf("[%s] done — found: %d  saved: %d  merged into existing: %d  skipped: %d%n",
                    sourceName, jobs.size(), saved, merged, skipped);
        }
        catch (Exception e)
        {
            log.setStatus(ScraperLog.Status.FAILED);
            log.setErrorMessage(e.getMessage());
            System.err.println("[" + sourceName + "] scraper failed: " + e.getMessage());
        }
        finally
        {
            scraperLogRepository.save(log);
            scraperHealthService.checkAndWarn(source);
        }
    }
}
