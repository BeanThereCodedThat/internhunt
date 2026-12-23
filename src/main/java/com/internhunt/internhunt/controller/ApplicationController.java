package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.Application;
import com.internhunt.internhunt.service.ApplicationService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/applications")
public class ApplicationController
{
    @Autowired
    private ApplicationService applicationService;

    @GetMapping("/user/{userId}")
    public ResponseEntity<?> getApplicationsByUser(@PathVariable Integer userId)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(applicationService.getApplicationsByUser(userId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Application> getApplicationById(@PathVariable Integer id)
    {
        return applicationService.getApplicationById(id)
                .filter(a -> ownedByCurrentUser(a))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<?> createApplication(@RequestBody Application application)
    {
        Integer ownerId = application.getUser() != null ? application.getUser().getId() : null;
        if (ownerId == null || !ownerId.equals(SecurityUtils.currentUserId()))
            return ResponseEntity.status(403).build();
        application.setId(null); // a client-supplied id would overwrite that row
        return ResponseEntity.ok(applicationService.createApplication(application));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Application> updateApplication(@PathVariable Integer id, @RequestBody Application application)
    {
        return applicationService.getApplicationById(id)
                .filter(this::ownedByCurrentUser)
                .map(existing ->
                {
                    application.setId(id);
                    application.setUser(existing.getUser()); // ownership can't be reassigned via update
                    return ResponseEntity.ok(applicationService.updateApplication(application));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteApplication(@PathVariable Integer id)
    {
        return applicationService.getApplicationById(id)
                .filter(this::ownedByCurrentUser)
                .map(app ->
                {
                    applicationService.deleteApplication(id);
                    return ResponseEntity.ok().<Void>build();
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private boolean ownedByCurrentUser(Application app)
    {
        Integer ownerId = app.getUser() != null ? app.getUser().getId() : null;
        return ownerId != null && ownerId.equals(SecurityUtils.currentUserId());
    }
}