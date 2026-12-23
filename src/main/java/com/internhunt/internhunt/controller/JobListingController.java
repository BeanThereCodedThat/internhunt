package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.dto.JobListingDTO;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.repository.JobSourceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/jobs")
public class JobListingController
{
    // FIX: constructor injection instead of @Autowired field injection
    private final JobListingRepository jobListingRepository;
    private final JobSourceRepository  jobSourceRepository;

    public JobListingController(JobListingRepository jobListingRepository, JobSourceRepository jobSourceRepository)
    {
        this.jobListingRepository = jobListingRepository;
        this.jobSourceRepository  = jobSourceRepository;
    }

    /**
     * GET /api/jobs
     * Params: page, size, search, source, type, remote, paid, category, location, featured
     *
     * paid=true  → only listings with a non-null / non-"Unpaid" stipend
     * paid=false → only listings explicitly flagged unpaid
     * (omit)     → no stipend filter (includes listings where pay is unknown)
     *
     * category=TECH | NON_TECH | UNSPECIFIED
     * (omit)   → no category filter
     *
     * location=<substring> → partial, case-insensitive match against the
     * free-text location field (e.g. "bangalore" also matches "Bengaluru,
     * Karnataka, India" only if that exact substring appears — see the
     * caveat in JobListingRepository.countByLocation about free-text city
     * name variants not cross-matching).
     *
     * featured=true → only companies on the curated "top tier" list (see
     * CompanyTierClassifier). Regardless of this flag, results are always
     * sorted with TOP-tier companies first, then by recency — that's what
     * makes "well-known companies show up on top" happen by default,
     * without needing to opt into a separate filter.
     */
    @GetMapping
    public ResponseEntity<?> getJobs(
            @RequestParam(defaultValue = "0")  int     page,
            @RequestParam(defaultValue = "20") int     size,
            @RequestParam(defaultValue = "")   String  search,
            @RequestParam(defaultValue = "")   String  source,
            @RequestParam(defaultValue = "")   String  type,
            @RequestParam(required = false)    Boolean remote,
            @RequestParam(required = false)    Boolean paid,
            @RequestParam(defaultValue = "")   String  category,
            @RequestParam(defaultValue = "")   String  location,
            @RequestParam(defaultValue = "false") boolean featured)
    {
        size = Math.min(size, 50);

        JobListing.ListingType listingType = null;
        if (!type.isBlank())
        {
            try
            {
                listingType = JobListing.ListingType.valueOf(type.toLowerCase());
            }
            catch (IllegalArgumentException ignored) {}
        }

        JobListing.Category jobCategory = null;
        if (!category.isBlank())
        {
            try
            {
                jobCategory = JobListing.Category.valueOf(category.toUpperCase());
            }
            catch (IllegalArgumentException ignored) {}
        }

        // FIX: `paid` was already accepted as a request param and documented
        // above, but was never actually passed into the repository query —
        // the filter had no effect regardless of what the client sent.
        Page<JobListing> resultsPage = jobListingRepository.search(
                search.isBlank() ? null : search,
                source.isBlank() ? null : source,
                listingType,
                remote,
                paid,
                jobCategory,
                location.isBlank() ? null : location,
                featured,
                PageRequest.of(page, size)
        );

        // One query for the whole page's source counts instead of one
        // findByJobId per card — see JobSourceRepository.countByJobIdIn.
        List<Integer> jobIds = resultsPage.getContent().stream().map(JobListing::getId).toList();
        Map<Integer, Integer> sourceCounts = new HashMap<>();
        for (Object[] row : jobSourceRepository.countByJobIdIn(jobIds))
            sourceCounts.put((Integer) row[0], ((Long) row[1]).intValue());

        Page<JobListingDTO> results = resultsPage.map(job ->
                JobListingDTO.from(job, sourceCounts.getOrDefault(job.getId(), 1)));

        return ResponseEntity.ok(results);
    }

    /**
     * GET /api/jobs/locations
     * Returns the most common location strings among active listings, each
     * with a count, sorted descending — used to populate the location
     * filter chips with values that actually appear in the data rather than
     * a fixed hardcoded city list.
     */
    @GetMapping("/locations")
    public ResponseEntity<?> getLocations(@RequestParam(defaultValue = "15") int limit)
    {
        var results = jobListingRepository.countByLocation().stream()
                .limit(Math.min(limit, 50))
                .map(row -> new LocationCount((String) row[0], (Long) row[1]))
                .toList();
        return ResponseEntity.ok(results);
    }

    private record LocationCount(String location, Long count) {}

    /** GET /api/jobs/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<?> getJob(@PathVariable Integer id)
    {
        return jobListingRepository.findById(id)
                .map(job -> ResponseEntity.ok(
                        JobListingDTO.from(job, jobSourceRepository.findByJobId(job.getId()).size())))
                .orElse(ResponseEntity.notFound().build());
    }
}