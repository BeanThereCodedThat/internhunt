package com.internhunt.internhunt.repository;

import com.internhunt.internhunt.entity.JobListing;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobListingRepository extends JpaRepository<JobListing, Integer>
{

    // ── Deadline tracking (used by SchedulerConfig) ─────────────────────── //
    List<JobListing> findByStatusAndDeadlineBetween(
            JobListing.Status status, LocalDateTime from, LocalDateTime to);

    List<JobListing> findByStatusAndDeadlineBefore(
            JobListing.Status status, LocalDateTime before);

    // ── Search with filters (used by JobListingController) ──────────────── //
    // Sort: TOP-tier companies first (see CompanyTierClassifier), then most
    // recent within each tier — this is what actually makes "Microsoft jobs
    // show up on top" happen, rather than just being visually badged.
    @Query("""
        SELECT j FROM JobListing j
        WHERE j.status = 'ACTIVE'
          AND (CAST(:search AS string) IS NULL
               OR LOWER(j.jobTitle)    LIKE LOWER(CONCAT('%',CAST(:search AS string),'%'))
               OR LOWER(j.companyName) LIKE LOWER(CONCAT('%',CAST(:search AS string),'%'))
               OR LOWER(j.description) LIKE LOWER(CONCAT('%',CAST(:search AS string),'%')))
          AND (CAST(:source AS string)   IS NULL OR LOWER(j.source.name) = LOWER(CAST(:source AS string)))
          AND (:type     IS NULL OR j.listingType = :type)
          AND (:remote   IS NULL OR j.isRemote    = :remote)
          AND (:paid     IS NULL OR j.isPaid      = :paid)
          AND (:category IS NULL OR j.category    = :category)
          AND (CAST(:location AS string) IS NULL OR LOWER(j.location) LIKE LOWER(CONCAT('%',CAST(:location AS string),'%')))
          AND (:featuredOnly = FALSE OR j.companyTier = 'TOP')
        ORDER BY CASE WHEN j.companyTier = 'TOP' THEN 0 ELSE 1 END, j.scrapedAt DESC
        """)
    Page<JobListing> search(
            @Param("search")       String search,
            @Param("source")       String source,
            @Param("type")         JobListing.ListingType type,
            @Param("remote")       Boolean remote,
            @Param("paid")         Boolean paid,
            @Param("category")     JobListing.Category category,
            @Param("location")     String location,
            @Param("featuredOnly") boolean featuredOnly,
            Pageable pageable
    );

    // ── Distinct locations for the location filter chips ────────────────── //
    // Only counts ACTIVE listings with a real location string (excludes nulls
    // and the generic placeholders some scrapers fall back to), and returns
    // the most common ones first so the UI can show a manageable chip list
    // instead of every ad-hoc location string ever scraped.
    @Query("""
        SELECT j.location, COUNT(j) FROM JobListing j
        WHERE j.status = 'ACTIVE'
          AND j.location IS NOT NULL
          AND j.location NOT IN ('Unknown', 'See listing', 'See post', 'India')
        GROUP BY j.location
        ORDER BY COUNT(j) DESC
        """)
    List<Object[]> countByLocation();

    // ── Stats (used by StatsController) ─────────────────────────────────── //
    long countByStatusAndListingType(JobListing.Status status, JobListing.ListingType type);
    long countByStatusAndIsRemoteTrue(JobListing.Status status);
    long countByStatusAndScrapedAtAfter(JobListing.Status status, LocalDateTime since);

    @Query("SELECT j.source.name, COUNT(j) FROM JobListing j WHERE j.status = 'ACTIVE' GROUP BY j.source.name")
    List<Object[]> countBySource();

    // ── Stale listings: no deadline and not seen lately (SchedulerConfig) ─ //
    @Query("""
        SELECT j FROM JobListing j
        WHERE j.status = 'ACTIVE'
          AND j.deadline IS NULL
          AND COALESCE(j.lastSeenAt, j.scrapedAt) < :cutoff
        """)
    List<JobListing> findStale(@Param("cutoff") LocalDateTime cutoff);

    // ── Cross-source dedup (used by ScraperService) ──────────────────────── //
    // Finds an existing ACTIVE listing with the same normalized
    // company+title so a repost on a different source can be merged into
    // it (new JobSource row) instead of creating a second card. Most
    // recent match wins if more than one somehow exists.
    Optional<JobListing> findFirstByNormalizedKeyAndStatusOrderByScrapedAtDesc(
            String normalizedKey, JobListing.Status status);
}
