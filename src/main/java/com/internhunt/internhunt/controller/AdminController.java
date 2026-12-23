package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.ScamReport;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.repository.UserRepository;
import com.internhunt.internhunt.service.ScamReportService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Admin-only endpoints — every method here starts with the same
 * SecurityUtils.isAdmin() check. This is deliberately a first pass, not a
 * full admin dashboard: a scam-report review queue (the concrete gap
 * identified earlier — reports were being created with no way to act on
 * them), a user list for support/investigation, and the ability to pull a
 * bad listing off the board.
 *
 * Getting an admin account: the first user ever registered on a fresh
 * database is auto-promoted (see AuthController.register). There's no
 * self-serve way to promote anyone else — that's intentional.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController
{
    @Autowired private UserRepository       userRepository;
    @Autowired private JobListingRepository jobListingRepository;
    @Autowired private ScamReportService    scamReportService;

    private ResponseEntity<Void> requireAdmin()
    {
        return SecurityUtils.isAdmin() ? null : ResponseEntity.status(403).build();
    }

    // ── Users ──────────────────────────────────────────────────────────────────
    // (Deliberately not the same shape as the old public GET /api/users this
    // replaced — that one leaked full profiles, including password
    // hashes were never stripped, to *anyone*. This returns a trimmed view
    // and is admin-only.)

    public record AdminUserView(Integer id, String name, String email, String role,
                                 Boolean emailVerified, String createdAt) {}

    @GetMapping("/users")
    public ResponseEntity<?> listUsers()
    {
        var denied = requireAdmin();
        if (denied != null) return denied;

        List<AdminUserView> users = userRepository.findAll().stream()
                .map(u -> new AdminUserView(
                        u.getId(), u.getName(), u.getEmail(),
                        u.getRole() != null ? u.getRole().name() : "USER",
                        u.getEmailVerified(),
                        u.getCreatedAt() != null ? u.getCreatedAt().toString() : null))
                .toList();
        return ResponseEntity.ok(users);
    }

    // ── Scam report queue ────────────────────────────────────────────────────────

    @GetMapping("/scam-reports")
    public ResponseEntity<?> scamReportQueue()
    {
        var denied = requireAdmin();
        if (denied != null) return denied;
        return ResponseEntity.ok(scamReportService.getAllScamReports());
    }

    public record UpdateSeverityRequest(String severity) {} // warning, confirmed_scam

    /**
     * PUT /api/admin/scam-reports/{id}/severity — the only HTTP path a
     * report's severity can become confirmed_scam through. User
     * submissions always start at `warning` (see
     * ScamReportService.submitUserReport); an admin reviewing the queue
     * escalates it here after actually verifying the claim, rather than
     * a report becoming "confirmed" the instant anyone files it.
     */
    @PutMapping("/scam-reports/{id}/severity")
    public ResponseEntity<?> updateScamReportSeverity(@PathVariable Integer id, @RequestBody UpdateSeverityRequest req)
    {
        var denied = requireAdmin();
        if (denied != null) return denied;

        ScamReport.Severity severity;
        try { severity = ScamReport.Severity.valueOf(req.severity()); }
        catch (IllegalArgumentException | NullPointerException e)
        {
            return ResponseEntity.badRequest().body(Map.of("error", "severity must be one of warning, confirmed_scam"));
        }

        try
        {
            return ResponseEntity.ok(scamReportService.updateSeverity(id, severity));
        }
        catch (IllegalArgumentException e)
        {
            return ResponseEntity.notFound().build();
        }
    }

    // ── Job moderation ───────────────────────────────────────────────────────────

    public record ModerateJobRequest(String status) {} // ACTIVE, CLOSED, EXPIRED, INVALID

    /**
     * PUT /api/admin/jobs/{id}/status — pulls a listing off the public
     * board without deleting it (sets status, doesn't drop the row), e.g.
     * marking something INVALID after it's confirmed as a scam report.
     */
    @PutMapping("/jobs/{id}/status")
    public ResponseEntity<?> moderateJob(@PathVariable Integer id, @RequestBody ModerateJobRequest req)
    {
        var denied = requireAdmin();
        if (denied != null) return denied;

        JobListing.Status status;
        try { status = JobListing.Status.valueOf(req.status()); }
        catch (IllegalArgumentException | NullPointerException e)
        {
            return ResponseEntity.badRequest().body(Map.of("error", "status must be one of ACTIVE, CLOSED, EXPIRED, INVALID"));
        }

        return jobListingRepository.findById(id)
                .map(job -> {
                    job.setStatus(status);
                    jobListingRepository.save(job);
                    return ResponseEntity.ok(Map.of("message", "Job " + id + " set to " + status));
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
