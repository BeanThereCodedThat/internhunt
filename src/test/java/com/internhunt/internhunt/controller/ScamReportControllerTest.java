package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.ScamReport;
import com.internhunt.internhunt.repository.ScamReportRepository;
import com.internhunt.internhunt.service.ScamReportService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Covers two things: the admin gate on scam-report deletion (this endpoint
 * lives outside /api/admin/**, so it's easy to imagine a future refactor
 * accidentally dropping the isAdmin() check while touching this
 * controller for an unrelated reason), and the createScamReport lockdown
 * — before that fix, POST /api/scam-reports took a raw ScamReport entity
 * straight from the request body, so any logged-in user could set
 * severity=confirmed_scam directly with no review step. These tests
 * exist so both regressions get caught immediately.
 */
@ExtendWith(MockitoExtension.class)
class ScamReportControllerTest
{
    @Mock private ScamReportService scamReportService;
    @Mock private ScamReportRepository scamReportRepository;

    private ScamReportController controller;

    @BeforeEach
    void setUp()
    {
        controller = new ScamReportController();
        setField("scamReportService", scamReportService);
        setField("scamReportRepository", scamReportRepository);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    private void setField(String name, Object value)
    {
        try
        {
            var field = ScamReportController.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(controller, value);
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException(e);
        }
    }

    private void authenticateAsUser(int userId)
    {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @Test
    void nonAdminCannotDeleteAScamReport()
    {
        authenticateAsUser(1);

        ResponseEntity<Void> response = controller.deleteScamReport(1);

        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(scamReportRepository);
    }

    @Test
    void unauthenticatedRequestCannotDeleteAScamReport()
    {
        ResponseEntity<Void> response = controller.deleteScamReport(1);

        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(scamReportRepository);
    }

    @Test
    void adminCanDeleteAScamReport()
    {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(1, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        ResponseEntity<Void> response = controller.deleteScamReport(1);

        assertEquals(200, response.getStatusCode().value());
        verify(scamReportRepository).deleteById(1);
    }

    @Test
    void unauthenticatedUserCannotSubmitAScamReport()
    {
        var req = new ScamReportController.ReportScamRequest("Acme Corp", null, null);

        ResponseEntity<?> response = controller.createScamReport(req);

        assertEquals(401, response.getStatusCode().value());
        verifyNoInteractions(scamReportService);
    }

    @Test
    void blankCompanyNameIsRejected()
    {
        authenticateAsUser(1);
        var req = new ScamReportController.ReportScamRequest("   ", null, null);

        ResponseEntity<?> response = controller.createScamReport(req);

        assertEquals(400, response.getStatusCode().value());
        verifyNoInteractions(scamReportService);
    }

    @Test
    void validSubmissionIsAccepted()
    {
        authenticateAsUser(7);
        ScamReport saved = new ScamReport();
        saved.setCompanyName("Acme Corp");
        saved.setSeverity(ScamReport.Severity.warning);
        when(scamReportService.submitUserReport("Acme Corp", "https://evidence.example", "scam reason", 7))
                .thenReturn(saved);

        var req = new ScamReportController.ReportScamRequest("Acme Corp", "https://evidence.example", "scam reason");
        ResponseEntity<?> response = controller.createScamReport(req);

        assertEquals(200, response.getStatusCode().value());
        // The controller can't be tricked into passing through a
        // client-supplied severity — submitUserReport's signature doesn't
        // even accept one, so there's nothing to pass through.
        verify(scamReportService).submitUserReport("Acme Corp", "https://evidence.example", "scam reason", 7);
    }

    @Test
    void duplicateSubmissionReturns409NotA500()
    {
        authenticateAsUser(7);
        when(scamReportService.submitUserReport(anyString(), any(), any(), eq(7)))
                .thenThrow(new ScamReportService.DuplicateReportException("You've already reported this company"));

        var req = new ScamReportController.ReportScamRequest("Acme Corp", null, null);
        ResponseEntity<?> response = controller.createScamReport(req);

        assertEquals(409, response.getStatusCode().value());
    }
}
