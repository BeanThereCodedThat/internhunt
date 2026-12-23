package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.JobListing;
import com.internhunt.internhunt.entity.Notification;
import com.internhunt.internhunt.entity.SavedSearch;
import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.repository.NotificationRepository;
import com.internhunt.internhunt.repository.SavedSearchRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class SavedSearchService
{
    @Autowired private SavedSearchRepository savedSearchRepository;
    @Autowired private NotificationRepository notificationRepository;

    public SavedSearch create(SavedSearch savedSearch)
    {
        return savedSearchRepository.save(savedSearch);
    }

    public List<SavedSearch> getByUser(Integer userId)
    {
        return savedSearchRepository.findByUserId(userId);
    }

    public java.util.Optional<SavedSearch> findById(Integer id)
    {
        return savedSearchRepository.findById(id);
    }

    public void delete(Integer id)
    {
        savedSearchRepository.deleteById(id);
    }

    /**
     * Called by ScraperService for every listing that's genuinely new (not
     * a cross-source merge into an existing one — merges already exist and
     * would otherwise re-notify every time a repost is found). Checks it
     * against every saved search and creates a notification for each match,
     * skipping a (user, job) pair that's already been notified in the last
     * day so a flaky scrape schedule can't spam someone.
     */
    public void checkAndNotify(JobListing job)
    {
        List<SavedSearch> allSearches = savedSearchRepository.findAll();
        LocalDateTime cutoff = LocalDateTime.now().minusHours(20);

        for (SavedSearch search : allSearches)
        {
            if (!matches(search, job)) continue;

            User user = search.getUser();
            if (user == null || user.getId() == null) continue;

            boolean alreadyNotified = notificationRepository
                    .existsByUserIdAndJobIdAndCreatedAtAfter(user.getId(), job.getId(), cutoff);
            if (alreadyNotified) continue;

            Notification notification = new Notification();
            notification.setUser(user);
            notification.setJob(job);
            notification.setMessage(buildMessage(search, job));
            notificationRepository.save(notification);
        }
    }

    private String buildMessage(SavedSearch search, JobListing job)
    {
        String label = (search.getLabel() != null && !search.getLabel().isBlank())
                ? search.getLabel() : "your saved search";
        return String.format("🎯 New match for %s: %s at %s",
                label, job.getJobTitle(), job.getCompanyName());
    }

    private boolean matches(SavedSearch search, JobListing job)
    {
        if (search.getKeyword() != null && !search.getKeyword().isBlank())
        {
            String kw = search.getKeyword().toLowerCase();
            boolean inTitle       = job.getJobTitle()   != null && job.getJobTitle().toLowerCase().contains(kw);
            boolean inCompany     = job.getCompanyName() != null && job.getCompanyName().toLowerCase().contains(kw);
            boolean inDescription = job.getDescription() != null && job.getDescription().toLowerCase().contains(kw);
            if (!inTitle && !inCompany && !inDescription) return false;
        }

        if (search.getSource() != null && !search.getSource().isBlank())
        {
            String jobSourceName = job.getSource() != null ? job.getSource().getName() : null;
            if (jobSourceName == null || !jobSourceName.equalsIgnoreCase(search.getSource())) return false;
        }

        if (search.getListingType() != null && search.getListingType() != job.getListingType())
            return false;

        if (search.getRemote() != null && !search.getRemote().equals(job.getIsRemote()))
            return false;

        if (search.getPaid() != null && !search.getPaid().equals(job.getIsPaid()))
            return false;

        if (search.getCategory() != null && search.getCategory() != job.getCategory())
            return false;

        if (search.getLocation() != null && !search.getLocation().isBlank())
        {
            String loc = job.getLocation();
            if (loc == null || !loc.toLowerCase().contains(search.getLocation().toLowerCase())) return false;
        }

        if (Boolean.TRUE.equals(search.getFeaturedOnly()) && job.getCompanyTier() != JobListing.CompanyTier.TOP)
            return false;

        return true;
    }
}
