package com.internhunt.internhunt.repository;

import com.internhunt.internhunt.entity.JobSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobSourceRepository extends JpaRepository<JobSource, Integer>
{
    Optional<JobSource> findBySourceUrl(String sourceUrl);

    List<JobSource> findByJobId(Integer jobId);

    // Batch source count per job, for a page of results — one query
    // instead of one findByJobId(id) per card. Object[] is [Integer jobId,
    // Long count]; JobListingController turns this into a Map.
    @Query("SELECT js.job.id, COUNT(js) FROM JobSource js WHERE js.job.id IN :jobIds GROUP BY js.job.id")
    List<Object[]> countByJobIdIn(@Param("jobIds") List<Integer> jobIds);
}