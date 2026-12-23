package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.util.SecurityUtils;

import com.internhunt.internhunt.entity.Skill;
import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.entity.UserSkill;
import com.internhunt.internhunt.repository.SkillRepository;
import com.internhunt.internhunt.repository.UserRepository;
import com.internhunt.internhunt.repository.UserSkillRepository;
import com.internhunt.internhunt.service.ResumeParsingService;
import com.internhunt.internhunt.service.SkillCatalog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resume upload + parsing.
 *
 * POST /api/resume/parse            — stateless: parse a resume and return
 *                                      the extracted fields WITHOUT saving
 *                                      anything. Used to prefill the
 *                                      create-profile form before a user
 *                                      even exists yet.
 * POST /api/users/{id}/resume       — parse a resume AND persist it against
 *                                      an existing user: fills any blank
 *                                      profile fields, caches the raw resume
 *                                      text, and adds any newly-recognized
 *                                      skills the user doesn't already have
 *                                      (existing skills/proficiencies are
 *                                      left untouched, never downgraded).
 */
@RestController
@RequestMapping("/api")
public class ResumeController
{
    @Autowired private ResumeParsingService resumeParsingService;
    @Autowired private UserRepository       userRepository;
    @Autowired private SkillRepository      skillRepository;
    @Autowired private UserSkillRepository  userSkillRepository;

    @PostMapping("/resume/parse")
    public ResponseEntity<?> parseResume(@RequestParam("file") MultipartFile file)
    {
        try
        {
            ResumeParsingService.ParsedResume parsed = resumeParsingService.parse(file);
            return ResponseEntity.ok(toResponse(parsed));
        }
        catch (IllegalArgumentException e)
        {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        catch (Exception e)
        {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to parse resume: " + e.getMessage()));
        }
    }

    @PostMapping("/users/{userId}/resume")
    @Transactional
    public ResponseEntity<?> uploadResume(
            @PathVariable Integer userId,
            @RequestParam("file") MultipartFile file)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) return ResponseEntity.notFound().build();

        ResumeParsingService.ParsedResume parsed;
        try
        {
            parsed = resumeParsingService.parse(file);
        }
        catch (IllegalArgumentException e)
        {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        catch (Exception e)
        {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to parse resume: " + e.getMessage()));
        }

        User user = userOpt.get();

        // Only fill in blanks — never silently overwrite something the user
        // already entered themselves.
        if (isBlank(user.getPhone())       && parsed.phone()       != null) user.setPhone(parsed.phone());
        if (isBlank(user.getGithubUrl())   && parsed.githubUrl()   != null) user.setGithubUrl(parsed.githubUrl());
        if (isBlank(user.getLinkedinUrl()) && parsed.linkedinUrl() != null) user.setLinkedinUrl(parsed.linkedinUrl());

        user.setResumeFileName(file.getOriginalFilename());
        user.setResumeText(parsed.fullText());
        userRepository.save(user);

        // Add newly-recognized skills; skip ones the user already has so we
        // never touch a proficiency they've already set themselves.
        List<UserSkill> existing = userSkillRepository.findByUserId(userId);
        var existingSkillIds = existing.stream().map(us -> us.getSkill().getId()).toList();

        int added = 0;
        for (ResumeParsingService.ParsedSkill ps : parsed.skills())
        {
            Skill skill = skillRepository.findByNameIgnoreCase(ps.name())
                    .orElseGet(() ->
                    {
                        Skill s = new Skill();
                        s.setName(ps.name());
                        s.setCategory(SkillCatalog.categoryOf(ps.name()));
                        return skillRepository.save(s);
                    });

            if (existingSkillIds.contains(skill.getId())) continue;

            UserSkill us = new UserSkill();
            us.setUser(user);
            us.setSkill(skill);
            us.setProficiency(ps.proficiency());
            userSkillRepository.save(us);
            added++;
        }

        return ResponseEntity.ok(Map.of(
                "parsed", toResponse(parsed),
                "skillsAdded", added,
                "user", user
        ));
    }

    private Map<String, Object> toResponse(ResumeParsingService.ParsedResume p)
    {
        return Map.of(
                "name", p.name() == null ? "" : p.name(),
                "email", p.email() == null ? "" : p.email(),
                "phone", p.phone() == null ? "" : p.phone(),
                "githubUrl", p.githubUrl() == null ? "" : p.githubUrl(),
                "linkedinUrl", p.linkedinUrl() == null ? "" : p.linkedinUrl(),
                "skills", p.skills()
        );
    }

    private boolean isBlank(String s) { return s == null || s.isBlank(); }
}
