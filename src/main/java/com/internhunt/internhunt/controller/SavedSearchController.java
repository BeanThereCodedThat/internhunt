package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.SavedSearch;
import com.internhunt.internhunt.service.SavedSearchService;
import com.internhunt.internhunt.service.UserService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;


/**
 * GET/POST/DELETE for saved searches ("alerts") — a saved filter
 * combination that generates a Notification whenever a newly scraped
 * listing matches it. Matching itself happens in
 * SavedSearchService.checkAndNotify(), called from ScraperService for
 * every genuinely new listing.
 *
 * Every endpoint here checks the request against SecurityUtils.currentUserId()
 * rather than trusting the userId in the path/body — otherwise any logged-in
 * user could read or delete another user's alerts just by changing the id
 * in the URL.
 */
@RestController
@RequestMapping("/api/saved-searches")
public class SavedSearchController
{
    @Autowired private SavedSearchService savedSearchService;
    @Autowired private UserService userService;

    @GetMapping("/user/{userId}")
    public ResponseEntity<?> getByUser(@PathVariable Integer userId)
    {
        if (!userId.equals(SecurityUtils.currentUserId()))
            return ResponseEntity.status(403).build();
        return ResponseEntity.ok(savedSearchService.getByUser(userId));
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody CreateSavedSearchRequest req)
    {
        Integer currentUserId = SecurityUtils.currentUserId();
        if (currentUserId == null || !currentUserId.equals(req.userId()))
            return ResponseEntity.status(403).build();

        return userService.getUserById(req.userId())
                .<ResponseEntity<?>>map(user -> {
                    SavedSearch search = new SavedSearch();
                    search.setUser(user);
                    search.setLabel(req.label());
                    search.setKeyword(req.keyword());
                    search.setSource(req.source());
                    search.setRemote(req.remote());
                    search.setPaid(req.paid());
                    search.setLocation(req.location());
                    search.setFeaturedOnly(req.featuredOnly() != null && req.featuredOnly());

                    if (req.listingType() != null && !req.listingType().isBlank())
                    {
                        try { search.setListingType(JobListing.ListingType.valueOf(req.listingType().toLowerCase())); }
                        catch (IllegalArgumentException ignored) {}
                    }
                    if (req.category() != null && !req.category().isBlank())
                    {
                        try { search.setCategory(JobListing.Category.valueOf(req.category().toUpperCase())); }
                        catch (IllegalArgumentException ignored) {}
                    }

                    return ResponseEntity.ok(savedSearchService.create(search));
                })
                .orElseGet(() -> ResponseEntity.badRequest().body("Unknown userId: " + req.userId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Integer id)
    {
        var existing = savedSearchService.findById(id);
        if (existing.isEmpty()) return ResponseEntity.notFound().build();

        Integer ownerId = existing.get().getUser() != null ? existing.get().getUser().getId() : null;
        if (ownerId == null || !ownerId.equals(SecurityUtils.currentUserId()))
            return ResponseEntity.status(403).build();

        savedSearchService.delete(id);
        return ResponseEntity.noContent().build();
    }

    public record CreateSavedSearchRequest(
            Integer userId,
            String  label,
            String  keyword,
            String  source,
            String  listingType,
            Boolean remote,
            Boolean paid,
            String  category,
            String  location,
            Boolean featuredOnly
    ) {}
}
