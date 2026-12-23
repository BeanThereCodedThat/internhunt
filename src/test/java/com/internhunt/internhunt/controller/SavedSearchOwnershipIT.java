package com.internhunt.internhunt.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end test for the ownership-check fix described in the project
 * history: every SavedSearch endpoint used to trust a client-supplied
 * userId, so any logged-in user could read/create/delete another user's
 * saved searches just by changing an id. This test registers two real
 * users, gets real JWTs for both via /api/auth/register, and asserts
 * user B is blocked from touching user A's data at every one of those
 * endpoints — not just that the code "looks right."
 *
 * Requires a real MySQL instance with schema.sql/seed.sql already
 * applied (same as InternhuntApplicationTests) — see CI workflow.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SavedSearchOwnershipIT
{
    @Autowired
    private TestRestTemplate rest;

    private record RegisteredUser(Integer id, String token) {}

    private RegisteredUser registerNewUser()
    {
        String email = "ownership-test-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> body = Map.of(
                "name", "Test User",
                "email", email,
                "password", "correct-horse-battery-staple"
        );

        ResponseEntity<Map> response = rest.postForEntity("/api/auth/register", body, Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(), "registration should succeed: " + response.getBody());

        String token = (String) response.getBody().get("token");
        Map<?, ?> user = (Map<?, ?>) response.getBody().get("user");
        Integer id = (Integer) user.get("id");
        assertNotNull(token);
        assertNotNull(id);
        return new RegisteredUser(id, token);
    }

    private HttpHeaders authHeaders(String token)
    {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }

    @Test
    void userCannotReadAnotherUsersSavedSearches()
    {
        RegisteredUser userA = registerNewUser();
        RegisteredUser userB = registerNewUser();

        ResponseEntity<String> response = rest.exchange(
                "/api/saved-searches/user/" + userA.id(),
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(userB.token())),
                String.class
        );

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    @Test
    void userCannotCreateASavedSearchOnBehalfOfAnotherUser()
    {
        RegisteredUser userA = registerNewUser();
        RegisteredUser userB = registerNewUser();

        Map<String, Object> body = new HashMap<>();
        body.put("userId", userA.id()); // userB trying to impersonate userA
        body.put("label", "impersonation attempt");
        body.put("keyword", "java");

        ResponseEntity<String> response = rest.exchange(
                "/api/saved-searches",
                HttpMethod.POST,
                new HttpEntity<>(body, authHeaders(userB.token())),
                String.class
        );

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    @Test
    void userCannotDeleteAnotherUsersSavedSearch()
    {
        RegisteredUser userA = registerNewUser();
        RegisteredUser userB = registerNewUser();

        // userA legitimately creates their own saved search
        Map<String, Object> body = new HashMap<>();
        body.put("userId", userA.id());
        body.put("label", "my real alert");
        body.put("keyword", "python");

        ResponseEntity<Map> created = rest.exchange(
                "/api/saved-searches",
                HttpMethod.POST,
                new HttpEntity<>(body, authHeaders(userA.token())),
                Map.class
        );
        assertEquals(HttpStatus.OK, created.getStatusCode(), "userA creating their own alert should succeed: " + created.getBody());
        Integer savedSearchId = (Integer) created.getBody().get("id");
        assertNotNull(savedSearchId);

        // userB tries to delete it
        ResponseEntity<String> deleteAttempt = rest.exchange(
                "/api/saved-searches/" + savedSearchId,
                HttpMethod.DELETE,
                new HttpEntity<>(authHeaders(userB.token())),
                String.class
        );
        assertEquals(HttpStatus.FORBIDDEN, deleteAttempt.getStatusCode());

        // and userA can still see it — confirms userB's attempt didn't succeed
        ResponseEntity<Object[]> stillThere = rest.exchange(
                "/api/saved-searches/user/" + userA.id(),
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(userA.token())),
                Object[].class
        );
        assertEquals(HttpStatus.OK, stillThere.getStatusCode());
        assertTrue(stillThere.getBody().length >= 1);

        // cleanup: userA deletes their own alert, which should work
        ResponseEntity<String> legitimateDelete = rest.exchange(
                "/api/saved-searches/" + savedSearchId,
                HttpMethod.DELETE,
                new HttpEntity<>(authHeaders(userA.token())),
                String.class
        );
        assertEquals(HttpStatus.NO_CONTENT, legitimateDelete.getStatusCode());
    }

    @Test
    void unauthenticatedRequestIsRejected()
    {
        RegisteredUser userA = registerNewUser();

        ResponseEntity<String> response = rest.exchange(
                "/api/saved-searches/user/" + userA.id(),
                HttpMethod.GET,
                HttpEntity.EMPTY, // no Authorization header at all
                String.class
        );

        // No authenticated principal at all means SecurityUtils.currentUserId()
        // returns null, which never equals a real userId — should be 403,
        // not accidentally treated as "userId == null == matches everything".
        assertTrue(
                response.getStatusCode() == HttpStatus.FORBIDDEN || response.getStatusCode() == HttpStatus.UNAUTHORIZED,
                "expected 403 or 401, got " + response.getStatusCode()
        );
    }
}
