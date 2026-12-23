package com.internhunt.internhunt.service;

import com.internhunt.internhunt.dto.MatchResult;
import com.internhunt.internhunt.entity.*;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.repository.JobRequiredSkillRepository;
import com.internhunt.internhunt.repository.UserRepository;
import com.internhunt.internhunt.repository.UserSkillRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Covers the partial-credit fix: before this, a user one proficiency
 * level below a skill's minimum scored identically to not having the
 * skill at all — a hard cliff rather than a gradient. These tests pin
 * down the new behavior so it doesn't quietly regress back to the cliff.
 */
@ExtendWith(MockitoExtension.class)
class MatchingServiceTest
{
    @Mock private UserRepository userRepository;
    @Mock private JobListingRepository jobListingRepository;
    @Mock private UserSkillRepository userSkillRepository;
    @Mock private JobRequiredSkillRepository jobRequiredSkillRepository;

    @InjectMocks private MatchingService matchingService;

    private static final int USER_ID = 1;
    private static final int JOB_ID = 100;

    @BeforeEach
    void stubExistenceChecks()
    {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(new User()));
        JobListing job = new JobListing();
        job.setId(JOB_ID);
        job.setJobTitle("Backend Intern");
        when(jobListingRepository.findById(JOB_ID)).thenReturn(Optional.of(job));
    }

    private Skill skill(int id, String name)
    {
        Skill s = new Skill();
        s.setId(id);
        s.setName(name);
        s.setCategory(Skill.Category.language);
        return s;
    }

    private UserSkill userSkill(Skill skill, int proficiency)
    {
        UserSkill us = new UserSkill();
        us.setSkill(skill);
        us.setProficiency(proficiency);
        return us;
    }

    private JobRequiredSkill required(Skill skill, int minProficiency, boolean mandatory)
    {
        JobRequiredSkill jrs = new JobRequiredSkill();
        jrs.setSkill(skill);
        jrs.setMinimumProficiency(minProficiency);
        jrs.setIsMandatory(mandatory);
        return jrs;
    }

    @Test
    void meetingTheMinimumProficiencyIsAFullMatch()
    {
        Skill java = skill(1, "Java");
        when(userSkillRepository.findByUserId(USER_ID)).thenReturn(List.of(userSkill(java, 3)));
        when(jobRequiredSkillRepository.findByJobId(JOB_ID)).thenReturn(List.of(required(java, 3, true)));

        MatchResult result = matchingService.fullMatch(USER_ID, JOB_ID);

        assertEquals(100, result.getScore());
        assertTrue(result.isMeetsRequirements());
        assertEquals(1, result.getMatched().size());
        assertFalse(result.getMatched().get(0).isPartial());
    }

    @Test
    void oneLevelBelowMinimumEarnsPartialCreditInsteadOfZero()
    {
        Skill java = skill(1, "Java");
        // User is proficiency 2, job wants 3 — one level short.
        when(userSkillRepository.findByUserId(USER_ID)).thenReturn(List.of(userSkill(java, 2)));
        when(jobRequiredSkillRepository.findByJobId(JOB_ID)).thenReturn(List.of(required(java, 3, true)));

        MatchResult result = matchingService.fullMatch(USER_ID, JOB_ID);

        // weight for a mandatory skill is 10, partial credit is half = 5,
        // total possible is 10 -> score 50, not 0.
        assertEquals(50, result.getScore());
        assertEquals(1, result.getMatched().size());
        assertTrue(result.getMatched().get(0).isPartial());
        assertTrue(result.getMissing().isEmpty(), "a partial match should not also appear in the missing list");
        // Still doesn't count as meeting requirements — partial credit
        // softens the score, not the pass/fail signal.
        assertFalse(result.isMeetsRequirements());
    }

    @Test
    void twoLevelsBelowMinimumGetsNoCreditAtAll()
    {
        Skill java = skill(1, "Java");
        // User is proficiency 1, job wants 3 — too far off for partial credit.
        when(userSkillRepository.findByUserId(USER_ID)).thenReturn(List.of(userSkill(java, 1)));
        when(jobRequiredSkillRepository.findByJobId(JOB_ID)).thenReturn(List.of(required(java, 3, true)));

        MatchResult result = matchingService.fullMatch(USER_ID, JOB_ID);

        assertEquals(0, result.getScore());
        assertTrue(result.getMatched().isEmpty());
        assertEquals(1, result.getMissing().size());
    }

    @Test
    void notHavingTheSkillAtAllStillGoesToMissing()
    {
        Skill java = skill(1, "Java");
        Skill python = skill(2, "Python");
        when(userSkillRepository.findByUserId(USER_ID)).thenReturn(List.of(userSkill(java, 3)));
        when(jobRequiredSkillRepository.findByJobId(JOB_ID)).thenReturn(List.of(required(python, 2, true)));

        MatchResult result = matchingService.fullMatch(USER_ID, JOB_ID);

        assertEquals(0, result.getScore());
        assertEquals(List.of("Python"), result.getMissing());
    }

    @Test
    void summaryReportsPartialMatchesSeparatelyFromFullMatches()
    {
        Skill java = skill(1, "Java");
        Skill python = skill(2, "Python");
        // java: full match. python: partial match (one level short).
        when(userSkillRepository.findByUserId(USER_ID)).thenReturn(
                List.of(userSkill(java, 3), userSkill(python, 1)));
        when(jobRequiredSkillRepository.findByJobId(JOB_ID)).thenReturn(
                List.of(required(java, 3, true), required(python, 2, true)));

        MatchResult result = matchingService.fullMatch(USER_ID, JOB_ID);

        assertTrue(result.getSummary().contains("1/2"), "summary should count only the full match in the X/Y count: " + result.getSummary());
        assertTrue(result.getSummary().contains("partial"), "summary should mention the partial match separately: " + result.getSummary());
    }
}
