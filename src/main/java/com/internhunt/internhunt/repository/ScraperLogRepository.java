package com.internhunt.internhunt.repository;

import com.internhunt.internhunt.entity.ScraperLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ScraperLogRepository extends JpaRepository<ScraperLog, Integer>
{

    // Most recent runs for a source, newest first — used to detect a
    // source that's gone quiet (e.g. the target site changed its markup
    // and the scraper now silently returns 0 results every time).
    List<ScraperLog> findTop5BySourceIdOrderByRunAtDesc(Integer sourceId);
}