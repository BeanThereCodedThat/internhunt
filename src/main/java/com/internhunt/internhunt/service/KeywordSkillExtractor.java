package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.JobRequiredSkill;
import com.internhunt.internhunt.entity.Skill;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.repository.JobRequiredSkillRepository;
import com.internhunt.internhunt.repository.SkillRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KeywordSkillExtractor — offline, keyword-based skill extraction from job
 * descriptions. No AI, no external API calls, no Ollama. Matches against a
 * static ~116-skill catalog.
 *
 * Algorithm per job:
 *   1. Combine title + description into one lowercase blob.
 *   2. Split at the first "nice to have / preferred / bonus" style marker —
 *      skills found before the marker are treated as mandatory, after as
 *      optional. No marker found = everything mandatory.
 *   3. Match catalog skill names via word-boundary regex for plain names,
 *      or substring containment for symbol-containing names (C++, .NET)
 *      where \b doesn't anchor correctly.
 *   4. Get-or-create each matched Skill row, then write a JobRequiredSkill.
 *
 * Triggered:
 *   - @Async after every successful scrape (called from ScraperService)
 *   - Manually via POST /api/skills/extract/{jobId}
 *   - In bulk via POST /api/skills/backfill
 */
@Service
public class KeywordSkillExtractor
{
    @Autowired private SkillRepository            skillRepository;
    @Autowired private JobRequiredSkillRepository jobRequiredSkillRepository;
    @Autowired private JobListingRepository       jobListingRepository;

    private static final int MANDATORY_PROFICIENCY = 2; // intermediate
    private static final int OPTIONAL_PROFICIENCY  = 1; // beginner

    private static final Pattern OPTIONAL_MARKER = Pattern.compile(
            "(?i)(nice[- ]to[- ]have|good[- ]to[- ]have|preferred\\s+skills?|"
            + "bonus\\s+points?|added advantage|brownie points?)");

    // ── Public API ───────────────────────────────────────────────────────────

    @Async
    public void extractSkillsForJob(JobListing job)
    {
        doExtract(job);
    }

    @Async
    public void backfillAll()
    {
        List<JobListing> jobs = jobListingRepository.findAll();
        System.out.println("[skill-extractor] backfill starting — " + jobs.size() + " jobs");

        for (JobListing job : jobs)
        {
            try
            {
                doExtract(job);
            }
            catch (Exception e)
            {
                System.err.println("[skill-extractor] failed for job " + job.getId() + ": " + e.getMessage());
            }
        }

        System.out.println("[skill-extractor] backfill complete");
    }

    // ── Core extraction ──────────────────────────────────────────────────────

    @Transactional
    protected void doExtract(JobListing job)
    {
        String title       = job.getJobTitle()    == null ? "" : job.getJobTitle();
        String description = job.getDescription() == null ? "" : job.getDescription();
        String fullText    = (title + "\n" + description).toLowerCase();

        if (fullText.isBlank())
        {
            return;
        }

        Matcher markerMatch  = OPTIONAL_MARKER.matcher(fullText);
        String  mandatoryText = fullText;
        String  optionalText  = "";

        if (markerMatch.find())
        {
            mandatoryText = fullText.substring(0, markerMatch.start());
            optionalText  = fullText.substring(markerMatch.start());
        }

        Set<String> mandatoryMatches = matchCatalog(mandatoryText);
        Set<String> optionalMatches  = matchCatalog(optionalText);
        optionalMatches.removeAll(mandatoryMatches); // mandatory wins if a skill appears on both sides

        if (mandatoryMatches.isEmpty() && optionalMatches.isEmpty())
        {
            return; // nothing recognized — MatchingService.noSkillData() handles this gracefully
        }

        // Idempotent: wipe any previous extraction for this job before writing fresh rows.
        jobRequiredSkillRepository.deleteByJobId(job.getId());

        List<JobRequiredSkill> toSave = new ArrayList<>();
        for (String name : mandatoryMatches)
        {
            toSave.add(buildRequiredSkill(job, name, true, MANDATORY_PROFICIENCY));
        }
        for (String name : optionalMatches)
        {
            toSave.add(buildRequiredSkill(job, name, false, OPTIONAL_PROFICIENCY));
        }

        jobRequiredSkillRepository.saveAll(toSave);

        System.out.println("[skill-extractor] job " + job.getId() + " — "
                + mandatoryMatches.size() + " mandatory, " + optionalMatches.size() + " optional");
    }

    private JobRequiredSkill buildRequiredSkill(JobListing job, String canonicalName, boolean mandatory, int proficiency)
    {
        Skill skill = getOrCreateSkill(canonicalName);

        JobRequiredSkill jrs = new JobRequiredSkill();
        jrs.setJob(job);
        jrs.setSkill(skill);
        jrs.setIsMandatory(mandatory);
        jrs.setMinimumProficiency(proficiency);
        return jrs;
    }

    private Skill getOrCreateSkill(String canonicalName)
    {
        return skillRepository.findByNameIgnoreCase(canonicalName)
                .orElseGet(() ->
                {
                    Skill s = new Skill();
                    s.setName(canonicalName);
                    s.setCategory(SkillCatalog.categoryOf(canonicalName));
                    return skillRepository.save(s);
                });
    }

    /** Returns canonical-cased catalog names found in the given lowercase text. */
    private Set<String> matchCatalog(String lowerText)
    {
        return SkillCatalog.match(lowerText);
    }
}
