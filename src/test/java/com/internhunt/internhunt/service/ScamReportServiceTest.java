package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.ScamReport;
import com.internhunt.internhunt.repository.ScamReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Covers the scam-report lockdown fix: before this, POST /api/scam-reports
 * took a raw ScamReport entity straight from the request body and saved
 * it as-is — any logged-in user could submit companyName +
 * severity=confirmed_scam directly, live immediately, no review step.
 * These tests pin down the two things that actually close that gap:
 * user submissions can never set severity themselves, and the same user
 * can't spam the same company repeatedly.
 */
@ExtendWith(MockitoExtension.class)
class ScamReportServiceTest
{
    @Mock private ScamReportRepository scamReportRepository;
    private ScamReportService service;

    private static final int USER_ID = 1;

    @BeforeEach
    void setUp()
    {
        service = new ScamReportService();
        try
        {
            var field = ScamReportService.class.getDeclaredField("scamReportRepository");
            field.setAccessible(true);
            field.set(service, scamReportRepository);
        }
        catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    @Test
    void userSubmissionAlwaysStartsAtWarningSeverityRegardlessOfInput()
    {
        when(scamReportRepository.existsByCompanyNameIgnoreCaseAndReportedByUserId("Acme Corp", USER_ID))
                .thenReturn(false);
        when(scamReportRepository.save(any(ScamReport.class))).thenAnswer(inv -> inv.getArgument(0));

        ScamReport saved = service.submitUserReport("Acme Corp", "https://evidence.example", "asked for payment", USER_ID);

        assertEquals(ScamReport.Severity.warning, saved.getSeverity());
        assertEquals(USER_ID, saved.getReportedByUserId());
        assertEquals("Acme Corp", saved.getCompanyName());
        assertEquals("asked for payment", saved.getReason());
    }

    @Test
    void duplicateSubmissionFromTheSameUserForTheSameCompanyIsRejected()
    {
        when(scamReportRepository.existsByCompanyNameIgnoreCaseAndReportedByUserId("Acme Corp", USER_ID))
                .thenReturn(true);

        assertThrows(ScamReportService.DuplicateReportException.class,
                () -> service.submitUserReport("Acme Corp", null, null, USER_ID));

        verify(scamReportRepository, never()).save(any());
    }

    @Test
    void adminEscalationUpdatesSeverity()
    {
        ScamReport existing = new ScamReport();
        existing.setId(5);
        existing.setCompanyName("Acme Corp");
        existing.setSeverity(ScamReport.Severity.warning);
        when(scamReportRepository.findById(5)).thenReturn(Optional.of(existing));
        when(scamReportRepository.save(any(ScamReport.class))).thenAnswer(inv -> inv.getArgument(0));

        ScamReport updated = service.updateSeverity(5, ScamReport.Severity.confirmed_scam);

        assertEquals(ScamReport.Severity.confirmed_scam, updated.getSeverity());
    }

    @Test
    void escalatingANonexistentReportThrows()
    {
        when(scamReportRepository.findById(999)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> service.updateSeverity(999, ScamReport.Severity.confirmed_scam));
    }
}
