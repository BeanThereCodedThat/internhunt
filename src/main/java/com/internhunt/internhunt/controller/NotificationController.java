package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.Notification;
import com.internhunt.internhunt.service.NotificationService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController
{
    @Autowired
    private NotificationService notificationService;

    @GetMapping("/user/{userId}")
    public ResponseEntity<?> getNotificationsByUser(@PathVariable Integer userId)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(notificationService.getNotificationsByUser(userId));
    }

    @GetMapping("/user/{userId}/unread")
    public ResponseEntity<?> getUnreadNotifications(@PathVariable Integer userId)
    {
        if (!userId.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(notificationService.getUnreadNotifications(userId));
    }

    @PutMapping("/{id}/read")
    public ResponseEntity<Notification> markAsRead(@PathVariable Integer id)
    {
        var existing = notificationService.findById(id);
        if (existing.isEmpty()) return ResponseEntity.notFound().build();

        Integer ownerId = existing.get().getUser() != null ? existing.get().getUser().getId() : null;
        if (ownerId == null || !ownerId.equals(SecurityUtils.currentUserId()))
            return ResponseEntity.status(403).build();

        return ResponseEntity.ok(notificationService.markAsRead(id));
    }
}