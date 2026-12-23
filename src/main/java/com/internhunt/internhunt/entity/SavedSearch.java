package com.internhunt.internhunt.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * A saved filter combination a user wants to be alerted about — e.g. "Tech
 * internships, remote, paid". Mirrors the filter params on
 * JobListingRepository.search() / GET /api/jobs so the same listing that
 * would show up in that search also triggers a notification when it's
 * first scraped. Null on any field means "don't filter on this", same
 * wildcard convention as the main search query.
 */
@Entity
@Table(name = "saved_searches")
public class SavedSearch
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // Short user-facing name shown in notifications, e.g.
    // "Tech internships at Top companies". Falls back to a generated
    // description if left blank — see SavedSearchService.
    @Column(length = 150)
    private String label;

    @Column(length = 200)
    private String keyword;

    @Column(length = 50)
    private String source;

    @Enumerated(EnumType.STRING)
    private JobListing.ListingType listingType;

    private Boolean remote;

    private Boolean paid;

    @Enumerated(EnumType.STRING)
    private JobListing.Category category;

    @Column(length = 200)
    private String location;

    @Column(nullable = false)
    private Boolean featuredOnly = false;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate()
    {
        createdAt = LocalDateTime.now();
    }

    // Getters and Setters
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getKeyword() { return keyword; }
    public void setKeyword(String keyword) { this.keyword = keyword; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public JobListing.ListingType getListingType() { return listingType; }
    public void setListingType(JobListing.ListingType listingType) { this.listingType = listingType; }

    public Boolean getRemote() { return remote; }
    public void setRemote(Boolean remote) { this.remote = remote; }

    public Boolean getPaid() { return paid; }
    public void setPaid(Boolean paid) { this.paid = paid; }

    public JobListing.Category getCategory() { return category; }
    public void setCategory(JobListing.Category category) { this.category = category; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public Boolean getFeaturedOnly() { return featuredOnly; }
    public void setFeaturedOnly(Boolean featuredOnly) { this.featuredOnly = featuredOnly; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
