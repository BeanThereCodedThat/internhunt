package com.internhunt.internhunt.dto;

import com.internhunt.internhunt.entity.JobListing;

import java.time.LocalDateTime;

// FIX: was a class with all-public fields (no encapsulation, no validation possible).
//      Changed to a Java record — immutable, concise, Jackson-serialisable.
public record JobListingDTO(
        Integer       id,
        String        jobTitle,
        String        companyName,
        String        location,
        Boolean       isRemote,
        String        stipend,
        Boolean       isPaid,
        String        category,
        String        companyTier,
        String        listingType,
        String        status,
        String        sourceUrl,
        String        sourceName,
        String        description,
        LocalDateTime scrapedAt,
        LocalDateTime postedAt,
        LocalDateTime deadline,
        // How many sources this listing has been seen on — the cross-source
        // dedup in ScraperService merges reposts into one JobListing with
        // multiple JobSource rows instead of one card per repost, so this
        // is >1 whenever that's happened. Defaults to 1 (unknown/not
        // computed) for callers that don't batch-fetch it — see the
        // two-arg overload below for the one that does.
        Integer       sourceCount
)
{
    public static JobListingDTO from(JobListing job)
    {
        return from(job, 1);
    }

    public static JobListingDTO from(JobListing job, Integer sourceCount)
    {
        return new JobListingDTO(
                job.getId(),
                job.getJobTitle(),
                job.getCompanyName(),
                job.getLocation(),
                job.getIsRemote(),
                job.getStipend(),
                job.getIsPaid(),
                job.getCategory()     != null ? job.getCategory().name()     : null,
                job.getCompanyTier()  != null ? job.getCompanyTier().name()  : null,
                job.getListingType()  != null ? job.getListingType().name()  : null,
                job.getStatus()       != null ? job.getStatus().name()       : null,
                job.getSourceUrl(),
                job.getSource()       != null ? job.getSource().getName()    : null,
                job.getDescription(),
                job.getScrapedAt(),
                job.getPostedAt(),
                job.getDeadline(),
                sourceCount != null ? sourceCount : 1
        );
    }
}