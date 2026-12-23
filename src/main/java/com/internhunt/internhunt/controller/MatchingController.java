package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.dto.JobListingDTO;
import com.internhunt.internhunt.service.KeywordSkillExtractor;
import com.internhunt.internhunt.service.MatchingService;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST endpoints for skill matching and extraction.
 *
 * GET  /api/match/{userId}/{jobId}          Full match breakdown
 * GET  /api/match/{userId}/scores?jobs=1,2  Batch quick scores for job cards
 * POST /api/skills/extract/{jobId}          Manually trigger for one job
 * POST /api/skills/backfill                 Backfill all existing jobs — admin only, expensive
 *
 * The three /api/match/{userId}/... endpoints check userId against
 * SecurityUtils.currentUserId() — a match score is derived from someone's
 * skill profile, so leaking it to other accounts leaks the skill profile.
 */
@RestController
public class MatchingController
{
    @Autowired private MatchingService       matchingService;
    @Autowired private KeywordSkillExtractor skillExtractor;
    @Autowired private JobListingRepository  jobListingRepository;

    // ── Matching ──────────────────────────────────────────────────────────────

    @GetMapping("/api/match/{userId}/{jobId}")
    public ResponseEntity<?> getMatch(
            @PathVariable Integer userId, @PathVariable Integer jobId)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        try { return ResponseEntity.ok(matchingService.fullMatch(userId, jobId)); }
        catch (Exception e) { return ResponseEntity.internalServerError().build(); }
    }

    @GetMapping("/api/match/{userId}/scores")
    public ResponseEntity<?> batchScores(
            @PathVariable Integer userId, @RequestParam List<Integer> jobs)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(matchingService.batchQuickScores(userId, jobs));
    }

    /**
     * GET /api/match/{userId}/suggestions?limit=10
     * Returns the user's best-matching ACTIVE job listings, ranked by the
     * same skill-match score used elsewhere — the "suggested matching job
     * profiles" feature. Empty list (not an error) if the user has no
     * skills yet, or none of their skills overlap with any job's required
     * skills.
     */
    @GetMapping("/api/match/{userId}/suggestions")
    public ResponseEntity<?> suggestions(
            @PathVariable Integer userId,
            @RequestParam(defaultValue = "10") int limit)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();

        List<MatchingService.JobSuggestion> suggestions =
                matchingService.suggestTopJobs(userId, Math.min(limit, 50));

        List<Map<String, Object>> result = suggestions.stream()
                .map(s -> Map.<String, Object>of(
                        "job", JobListingDTO.from(s.job()),
                        "score", s.score()))
                .toList();

        return ResponseEntity.ok(result);
    }

    // ── Skill Extraction ──────────────────────────────────────────────────────
    // Not user-scoped — these operate on jobs, not on someone's personal
    // data, so no ownership check applies. extractSkills just needs *some*
    // authenticated account (default SecurityConfig rule); backfillSkills
    // is an expensive bulk operation and is admin-gated below, same as
    // scam-report deletion.

    @PostMapping("/api/skills/extract/{jobId}")
    public ResponseEntity<?> extractSkills(@PathVariable Integer jobId)
    {
        return jobListingRepository.findById(jobId)
                .map(job ->
                {
                    skillExtractor.extractSkillsForJob(job);
                    return ResponseEntity.accepted()
                            .body(Map.of("message", "Extraction started for job " + jobId));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/api/skills/backfill")
    public ResponseEntity<?> backfillSkills()
    {
        if (!SecurityUtils.isAdmin()) return ResponseEntity.status(403).build();
        skillExtractor.backfillAll();
        return ResponseEntity.accepted()
                .body(Map.of("message", "Backfill started — check logs for progress."));
    }
}
