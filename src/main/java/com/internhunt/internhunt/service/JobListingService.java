package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.util.TextNormalizer;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class JobListingService
{
    // FIX: constructor injection
    private final JobListingRepository jobListingRepository;

    public JobListingService(JobListingRepository jobListingRepository)
    {
        this.jobListingRepository = jobListingRepository;
    }

    /** Called by ScraperService to persist each scraped job. */
    public JobListing createJobListing(JobListing job)
    {
        if (job.getStatus() == null)
            job.setStatus(JobListing.Status.ACTIVE);
        if (job.getLastSeenAt() == null)
            job.setLastSeenAt(LocalDateTime.now());
        if (job.getNormalizedKey() == null)
            job.setNormalizedKey(TextNormalizer.dedupKey(job.getCompanyName(), job.getJobTitle()));

        // Centralized classification: individual scrapers don't need to know
        // about paid/unpaid or tech/non-tech — every job passes through here
        // on its way to the database, so classifying once here covers all
        // ~15 scrapers instead of duplicating this logic in each of them.
        if (job.getIsPaid() == null)
            job.setIsPaid(JobClassifier.classifyPaid(job.getStipend()));
        if (job.getCategory() == null || job.getCategory() == JobListing.Category.UNSPECIFIED)
            job.setCategory(JobClassifier.classifyCategory(job.getJobTitle(), job.getDescription()));
        if (job.getCompanyTier() == null || job.getCompanyTier() == JobListing.CompanyTier.STANDARD)
            job.setCompanyTier(CompanyTierClassifier.classify(job.getCompanyName()));

        return jobListingRepository.save(job);
    }

    /**
     * Cross-source dedup lookup for ScraperService: is there already an
     * ACTIVE listing with this normalized company+title?
     */
    public Optional<JobListing> findActiveDuplicate(String companyName, String jobTitle)
    {
        String key = TextNormalizer.dedupKey(companyName, jobTitle);
        return jobListingRepository.findFirstByNormalizedKeyAndStatusOrderByScrapedAtDesc(
                key, JobListing.Status.ACTIVE);
    }

    /** Marks a listing as seen again, and revives it if it had expired but is still open. */
    public JobListing touchLastSeen(JobListing job)
    {
        LocalDateTime now = LocalDateTime.now();
        job.setLastSeenAt(now);
        if (job.getStatus() == JobListing.Status.EXPIRED
                && (job.getDeadline() == null || job.getDeadline().isAfter(now)))
            job.setStatus(JobListing.Status.ACTIVE);
        return jobListingRepository.save(job);
    }
}