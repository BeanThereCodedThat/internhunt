package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.ScamReport;
import com.internhunt.internhunt.service.ScamReportService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/scam-reports")
public class ScamReportController
{
    @Autowired
    private ScamReportService scamReportService;

    @GetMapping
    public List<ScamReport> getAllScamReports()
    {
        return scamReportService.getAllScamReports();
    }

    @GetMapping("/search")
    public List<ScamReport> searchScamReports(@RequestParam String company)
    {
        return scamReportService.searchScamReports(company);
    }

    /**
     * GET /api/scam-reports/check?company=CompanyName
     * Returns { flagged: true/false, severity, sourceUrl } for the frontend JobModal to display.
     */
    @GetMapping("/check")
    public ResponseEntity<?> checkCompany(@RequestParam String company)
    {
        List<ScamReport> reports = scamReportService.searchScamReports(company);

        if (reports.isEmpty())
        {
            return ResponseEntity.ok(Map.of("flagged", false));
        }

        ScamReport worst = reports.stream()
                .max(java.util.Comparator.comparing(r ->
                        r.getSeverity() == ScamReport.Severity.confirmed_scam ? 1 : 0))
                .orElse(reports.get(0));

        return ResponseEntity.ok(Map.of(
                "flagged",    true,
                "severity",   worst.getSeverity().name(),
                "sourceUrl",  worst.getSourceUrl(),
                "reportedAt", worst.getReportedAt() != null ? worst.getReportedAt().toString() : ""
        ));
    }

    /**
     * Only the fields a real user submission should ever control. No
     * severity (server always starts a user report at `warning` — see
     * ScamReportService.submitUserReport), no id, no reportedAt (set by
     * the entity's own @PrePersist regardless of what's sent here).
     */
    public record ReportScamRequest(String companyName, String sourceUrl, String reason) {}

    @PostMapping
    public ResponseEntity<?> createScamReport(@RequestBody ReportScamRequest req)
    {
        Integer userId = SecurityUtils.currentUserId();
        if (userId == null) return ResponseEntity.status(401).build();

        if (req.companyName() == null || req.companyName().isBlank())
            return ResponseEntity.badRequest().body(Map.of("error", "Company name is required."));
        if (req.companyName().length() > 200)
            return ResponseEntity.badRequest().body(Map.of("error", "Company name is too long."));

        try
        {
            ScamReport saved = scamReportService.submitUserReport(
                    req.companyName().trim(), req.sourceUrl(), req.reason(), userId);
            return ResponseEntity.ok(saved);
        }
        catch (ScamReportService.DuplicateReportException e)
        {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        }
    }

    // Was: any authenticated account could delete any scam report, since
    // there was no role system yet. Now closed — real admin-gating via the
    // role added for the admin/moderation tooling item.
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteScamReport(@PathVariable Integer id)
    {
        if (!SecurityUtils.isAdmin()) return ResponseEntity.status(403).build();
        scamReportRepository.deleteById(id);
        return ResponseEntity.ok().build();
    }

    @Autowired
    private com.internhunt.internhunt.repository.ScamReportRepository scamReportRepository;
}
