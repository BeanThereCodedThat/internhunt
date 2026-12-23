package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.ScamReport;
import com.internhunt.internhunt.repository.ScamReportRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class ScamReportService
{
    @Autowired
    private ScamReportRepository scamReportRepository;

    /**
     * Thrown for a duplicate submission (same user, same company). Caught
     * in the controller and turned into a 409, not a 500 — this is an
     * expected, user-facing condition, not a real error.
     */
    public static class DuplicateReportException extends RuntimeException
    {
        public DuplicateReportException(String message) { super(message); }
    }

    /**
     * The only path a real user's own report can take. Deliberately does
     * NOT accept a client-supplied severity or id — every user submission
     * starts as `warning`; only an admin can escalate to `confirmed_scam`
     * (see escalateSeverity below). Before this, POST /api/scam-reports
     * took a raw ScamReport straight from the request body and saved it
     * as-is: any logged-in user (a free registration) could submit
     * companyName + severity=confirmed_scam directly, and it went live
     * immediately with a red "Confirmed Scam" banner shown to every
     * visitor — no review step, no rate limit beyond the generic one, no
     * duplicate check. That's a real defamation/abuse vector, not a
     * hypothetical; this method replaces that path entirely.
     */
    public ScamReport submitUserReport(String companyName, String sourceUrl, String reason, Integer submittedByUserId)
    {
        if (scamReportRepository.existsByCompanyNameIgnoreCaseAndReportedByUserId(companyName, submittedByUserId))
        {
            throw new DuplicateReportException("You've already reported this company — an admin will review it.");
        }

        ScamReport report = new ScamReport();
        report.setCompanyName(companyName);
        report.setSourceUrl(sourceUrl);
        report.setReason(reason);
        report.setReportedByUserId(submittedByUserId);
        report.setSeverity(ScamReport.Severity.warning);
        return scamReportRepository.save(report);
    }

    /**
     * Admin-only (enforced in AdminController, same as every other admin
     * action) — the sole way a report's severity can become
     * confirmed_scam via the HTTP API. RedditScraper's auto-flagging
     * writes directly through the repository and is unaffected by this;
     * it was already the one path allowed to set confirmed_scam
     * automatically, based on its own keyword heuristic rather than raw
     * user input.
     */
    public ScamReport updateSeverity(Integer reportId, ScamReport.Severity severity)
    {
        ScamReport report = scamReportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException("Scam report not found: " + reportId));
        report.setSeverity(severity);
        return scamReportRepository.save(report);
    }

    public List<ScamReport> getAllScamReports()
    {
        return scamReportRepository.findAll();
    }

    public List<ScamReport> searchScamReports(String companyName)
    {
        return scamReportRepository.findByCompanyNameContainingIgnoreCase(companyName);
    }
}