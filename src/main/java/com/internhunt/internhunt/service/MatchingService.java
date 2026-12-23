package com.internhunt.internhunt.service;

import com.internhunt.internhunt.dto.MatchResult;
import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.JobRequiredSkill;
import com.internhunt.internhunt.entity.UserSkill;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.repository.JobRequiredSkillRepository;
import com.internhunt.internhunt.repository.UserRepository;
import com.internhunt.internhunt.repository.UserSkillRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * MatchingService — pure deterministic skill matching. No AI, no external calls.
 *
 * Scoring:
 *   Mandatory skill match  = 10 pts
 *   Optional skill match   =  3 pts
 *   Score = (earned / total) × 100
 *
 * Used by:
 *   GET /api/match/{userId}/{jobId}         — full breakdown
 *   GET /api/match/{userId}/scores?jobs=... — batch scores for job cards
 */
@Service
public class MatchingService
{
    @Autowired private UserRepository             userRepository;
    @Autowired private JobListingRepository       jobListingRepository;
    @Autowired private UserSkillRepository        userSkillRepository;
    @Autowired private JobRequiredSkillRepository jobRequiredSkillRepository;

    // ── Public API ────────────────────────────────────────────────────────────

    /** Full match result with skill breakdown. */
    public MatchResult fullMatch(Integer userId, Integer jobId)
    {
        if (userRepository.findById(userId).isEmpty()
                || jobListingRepository.findById(jobId).isEmpty())
            return MatchResult.noProfile();

        List<UserSkill>        userSkills = userSkillRepository.findByUserId(userId);
        List<JobRequiredSkill> required   = jobRequiredSkillRepository.findByJobId(jobId);

        if (userSkills.isEmpty()) return MatchResult.noProfile();
        if (required.isEmpty())
            return MatchResult.noSkillData(
                    jobListingRepository.findById(jobId).get().getJobTitle());

        return computeMatch(userSkills, required);
    }

    /** Batch scores for a page of job cards — one DB call per job, no AI. */
    public Map<Integer, Integer> batchQuickScores(Integer userId, List<Integer> jobIds)
    {
        List<UserSkill> userSkills = userSkillRepository.findByUserId(userId);
        Map<Integer, Integer> scores = new HashMap<>();

        if (userSkills.isEmpty())
        {
            jobIds.forEach(id -> scores.put(id, -1));
            return scores;
        }

        for (Integer jobId : jobIds)
        {
            List<JobRequiredSkill> required = jobRequiredSkillRepository.findByJobId(jobId);
            scores.put(jobId, required.isEmpty() ? -1 : computeMatch(userSkills, required).getScore());
        }
        return scores;
    }

    /**
     * Suggests the best-matching ACTIVE jobs for a user based on their
     * current skills — the "suggested job profile" feature surfaced after
     * a resume upload or skill update.
     *
     * Only considers jobs that share at least one required skill with the
     * user (via JobRequiredSkillRepository.findDistinctJobIdsBySkillIdIn)
     * rather than scoring every active listing, since a user's skill set is
     * typically a small fraction of the catalog and this keeps the query
     * cheap regardless of how many jobs are in the table.
     */
    public List<JobSuggestion> suggestTopJobs(Integer userId, int limit)
    {
        List<UserSkill> userSkills = userSkillRepository.findByUserId(userId);
        if (userSkills.isEmpty()) return List.of();

        List<Integer> skillIds = userSkills.stream()
                .map(us -> us.getSkill().getId())
                .distinct()
                .toList();

        List<Integer> candidateJobIds = jobRequiredSkillRepository.findDistinctJobIdsBySkillIdIn(skillIds);
        if (candidateJobIds.isEmpty()) return List.of();

        return candidateJobIds.stream()
                .map(jobListingRepository::findById)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .filter(job -> job.getStatus() == JobListing.Status.ACTIVE)
                .map(job ->
                {
                    List<JobRequiredSkill> required = jobRequiredSkillRepository.findByJobId(job.getId());
                    int score = required.isEmpty() ? -1 : computeMatch(userSkills, required).getScore();
                    return new JobSuggestion(job, score);
                })
                .filter(s -> s.score() >= 0)
                .sorted((a, b) -> Integer.compare(b.score(), a.score()))
                .limit(limit)
                .toList();
    }

    /** Pairs a job with the user's match score against it, for suggestion lists. */
    public record JobSuggestion(JobListing job, int score) {}

    // ── Core computation ──────────────────────────────────────────────────────

    private MatchResult computeMatch(List<UserSkill> userSkills, List<JobRequiredSkill> required)
    {
        // Build lookups
        Map<Integer, Integer> byId   = userSkills.stream().collect(
                Collectors.toMap(us -> us.getSkill().getId(), UserSkill::getProficiency, (a, b) -> a));
        Map<String, Integer>  byName = userSkills.stream().collect(
                Collectors.toMap(us -> us.getSkill().getName().toLowerCase(), UserSkill::getProficiency, (a, b) -> a));

        List<MatchResult.SkillMatch> matched  = new ArrayList<>();
        List<String>                 missing  = new ArrayList<>();
        int total = 0, earned = 0;
        boolean meetsAll = true;

        for (JobRequiredSkill jrs : required)
        {
            int weight = jrs.getIsMandatory() ? 10 : 3;
            total += weight;

            Integer userP = byId.get(jrs.getSkill().getId());
            if (userP == null) userP = byName.get(jrs.getSkill().getName().toLowerCase());

            int minRequired = jrs.getMinimumProficiency();

            if (userP != null && userP >= minRequired)
            {
                earned += weight;
                matched.add(new MatchResult.SkillMatch(
                        jrs.getSkill().getName(), userP, minRequired, jrs.getIsMandatory()));
            }
            else if (userP != null && minRequired > 1 && userP == minRequired - 1)
            {
                // One proficiency level short, not zero — a self-rated 2/3
                // "know the basics" vs a required 3/3 "comfortable" isn't
                // the same gap as not knowing the skill at all, so it
                // shouldn't score the same as not knowing it at all either.
                // Still doesn't count toward meetsRequirements below — this
                // only softens the score, not the pass/fail signal.
                int partialCredit = weight / 2;
                earned += partialCredit;
                matched.add(new MatchResult.SkillMatch(
                        jrs.getSkill().getName(), userP, minRequired, jrs.getIsMandatory(), true));
                if (jrs.getIsMandatory()) meetsAll = false;
            }
            else
            {
                missing.add(jrs.getSkill().getName());
                if (jrs.getIsMandatory()) meetsAll = false;
            }
        }

        // Bonus: skills the user has that the job doesn't require
        Set<String> requiredNames = required.stream()
                .map(jrs -> jrs.getSkill().getName().toLowerCase())
                .collect(Collectors.toSet());
        List<String> bonus = userSkills.stream()
                .map(us -> us.getSkill().getName())
                .filter(n -> !requiredNames.contains(n.toLowerCase()))
                .limit(5)
                .collect(Collectors.toList());

        int score = total == 0 ? 0 : (int) Math.round((double) earned / total * 100);
        long fullMatchCount = matched.stream().filter(m -> !m.isPartial()).count();
        long partialMatchCount = matched.stream().filter(MatchResult.SkillMatch::isPartial).count();

        MatchResult r = new MatchResult();
        r.setScore(score);
        r.setSummary(buildSummary((int) fullMatchCount, (int) partialMatchCount, required.size(), missing));
        r.setMatched(matched);
        r.setMissing(missing);
        r.setBonus(bonus);
        r.setMeetsRequirements(meetsAll);
        return r;
    }

    private String buildSummary(int fullMatches, int partialMatches, int total, List<String> missing)
    {
        String s = "You match " + fullMatches + "/" + total + " required skills";
        if (partialMatches > 0)
        {
            s += " (+" + partialMatches + " partial)";
        }
        if (missing.isEmpty() && partialMatches == 0) return s + " — great fit!";
        if (missing.isEmpty()) return s;
        int show = Math.min(missing.size(), 3);
        s += ". Missing: " + String.join(", ", missing.subList(0, show));
        if (missing.size() > 3) s += " +" + (missing.size() - 3) + " more";
        return s;
    }
}
