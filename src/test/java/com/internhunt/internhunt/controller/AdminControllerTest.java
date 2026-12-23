package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.repository.JobListingRepository;
import com.internhunt.internhunt.repository.UserRepository;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Every AdminController endpoint gates on SecurityUtils.isAdmin() — this
 * is the actual security boundary behind "admin mode" (the frontend route
 * guard in AdminDashboard.jsx is UX only, easily bypassed by anyone
 * calling the API directly). These tests exist to prove that boundary
 * really holds for every endpoint, not just the ones someone remembers
 * to check by hand.
 */
@ExtendWith(MockitoExtension.class)
class AdminControllerTest
{
    @Mock private UserRepository userRepository;
    @Mock private JobListingRepository jobListingRepository;
    @Mock private ScamReportService scamReportService;

    private AdminController controller;

    private void authenticateAs(String role)
    {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(1, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @BeforeEach
    void setUp()
    {
        controller = new AdminController();
        setField("userRepository", userRepository);
        setField("jobListingRepository", jobListingRepository);
        setField("scamReportService", scamReportService);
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
            var field = AdminController.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(controller, value);
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException(e);
        }
    }

    @Test
    void nonAdminIsRejectedFromListingUsers()
    {
        authenticateAs("USER");
        ResponseEntity<?> response = controller.listUsers();
        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(userRepository);
    }

    @Test
    void nonAdminIsRejectedFromScamReportQueue()
    {
        authenticateAs("USER");
        ResponseEntity<?> response = controller.scamReportQueue();
        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(scamReportService);
    }

    @Test
    void nonAdminIsRejectedFromJobModeration()
    {
        authenticateAs("USER");
        var req = new AdminController.ModerateJobRequest("INVALID");
        ResponseEntity<?> response = controller.moderateJob(1, req);
        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(jobListingRepository);
    }

    @Test
    void unauthenticatedRequestIsRejectedFromEveryEndpoint()
    {
        // No authenticateAs() call at all — SecurityContextHolder is empty,
        // simulating a request that never had a valid JWT in the first place.
        assertEquals(403, controller.listUsers().getStatusCode().value());
        assertEquals(403, controller.scamReportQueue().getStatusCode().value());
        assertEquals(403, controller.moderateJob(1, new AdminController.ModerateJobRequest("ACTIVE")).getStatusCode().value());
    }

    @Test
    void adminCanListUsersAndPasswordHashIsNeverIncludedInTheView()
    {
        authenticateAs("ADMIN");
        User u = new User();
        u.setId(1); u.setName("Alice"); u.setEmail("alice@example.com");
        u.setPasswordHash("super-secret-bcrypt-hash");
        u.setRole(User.Role.USER);
        u.setEmailVerified(true);
        when(userRepository.findAll()).thenReturn(List.of(u));

        ResponseEntity<?> response = controller.listUsers();

        assertEquals(200, response.getStatusCode().value());
        @SuppressWarnings("unchecked")
        List<AdminController.AdminUserView> views = (List<AdminController.AdminUserView>) response.getBody();
        assertEquals(1, views.size());
        assertEquals("alice@example.com", views.get(0).email());
        // AdminUserView's record components don't include passwordHash at
        // all — there's no field to even accidentally leak it through,
        // unlike returning the full User entity would risk.
    }

    @Test
    void adminCanModerateAJobsStatus()
    {
        authenticateAs("ADMIN");
        JobListing job = new JobListing();
        job.setId(5);
        when(jobListingRepository.findById(5)).thenReturn(Optional.of(job));

        ResponseEntity<?> response = controller.moderateJob(5, new AdminController.ModerateJobRequest("INVALID"));

        assertEquals(200, response.getStatusCode().value());
        assertEquals(JobListing.Status.INVALID, job.getStatus());
        verify(jobListingRepository).save(job);
    }

    @Test
    void adminModeratingWithAnInvalidStatusValueGetsABadRequestNotA500()
    {
        authenticateAs("ADMIN");
        ResponseEntity<?> response = controller.moderateJob(5, new AdminController.ModerateJobRequest("NOT_A_REAL_STATUS"));
        assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void nonAdminCannotEscalateAScamReportSeverity()
    {
        authenticateAs("USER");
        var req = new AdminController.UpdateSeverityRequest("confirmed_scam");

        ResponseEntity<?> response = controller.updateScamReportSeverity(1, req);

        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(scamReportService);
    }

    @Test
    void adminCanEscalateAScamReportToConfirmed()
    {
        authenticateAs("ADMIN");
        com.internhunt.internhunt.entity.ScamReport updated = new com.internhunt.internhunt.entity.ScamReport();
        updated.setSeverity(com.internhunt.internhunt.entity.ScamReport.Severity.confirmed_scam);
        when(scamReportService.updateSeverity(1, com.internhunt.internhunt.entity.ScamReport.Severity.confirmed_scam))
                .thenReturn(updated);

        ResponseEntity<?> response = controller.updateScamReportSeverity(1, new AdminController.UpdateSeverityRequest("confirmed_scam"));

        assertEquals(200, response.getStatusCode().value());
    }

    @Test
    void escalatingWithAnInvalidSeverityValueGetsABadRequestNotA500()
    {
        authenticateAs("ADMIN");
        ResponseEntity<?> response = controller.updateScamReportSeverity(1, new AdminController.UpdateSeverityRequest("NOT_REAL"));
        assertEquals(400, response.getStatusCode().value());
    }
}
