package com.internhunt.internhunt.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "job_listings")
public class JobListing
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 200)
    private String companyName;

    @Column(nullable = false, length = 200)
    private String jobTitle;

    @Column(length = 100)
    private String stipend;

    @Column(length = 200)
    private String location;

    @Column(nullable = false)
    private Boolean isRemote = false;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ListingType listingType = ListingType.internship;

    // Whether the listing offers pay/stipend. Null = not yet classified /
    // genuinely unclear from the source data (kept distinct from "false" so
    // "unpaid" isn't asserted without evidence).
    private Boolean isPaid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Category category = Category.UNSPECIFIED;

    // Reputation tier used to surface well-known/desirable companies first.
    // TOP is a curated, editable list (see CompanyTierClassifier) — not an
    // objective ranking, just a starting set the person running this app
    // can extend.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CompanyTier companyTier = CompanyTier.STANDARD;

    @ManyToOne
    @JoinColumn(name = "source_id", nullable = false)
    private Source source;

    @Column(nullable = false, unique = true, length = 500)
    private String sourceUrl;

    private LocalDateTime postedAt;

    private LocalDateTime deadline;

    @Column(updatable = false)
    private LocalDateTime scrapedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.ACTIVE;

    private LocalDateTime lastSeenAt;

    private LocalDateTime lastCheckedAt;

    // Cross-source dedup key: lowercased, punctuation-stripped
    // "companyName|jobTitle". The same internship is often posted to
    // several sources (a company's own careers page AND Unstop AND
    // Internshala) under different URLs — this lets ScraperService
    // recognize that as one listing instead of three separate cards.
    // See com.internhunt.internhunt.util.TextNormalizer.
    @Column(length = 300)
    private String normalizedKey;

    public enum Status
    {
        ACTIVE,
        CLOSED,
        EXPIRED,
        INVALID
    }

    @PrePersist
    protected void onCreate()
    {
        scrapedAt = LocalDateTime.now();
    }

    public enum ListingType
    {
        internship,
        full_time,
        contract
    }

    /**
     * Broad field classification used for the Tech / Non-tech filter.
     * UNSPECIFIED covers listings where the title/description don't clearly
     * signal either way (e.g. generic "Operations Associate" with no domain
     * hints) — deliberately not forced into TECH or NON_TECH without signal.
     */
    public enum Category
    {
        TECH,
        NON_TECH,
        UNSPECIFIED
    }

    public enum CompanyTier
    {
        TOP,
        STANDARD
    }

    // Getters and Setters
    public Integer getId()
    {
        return id;
    }

    public void setId(Integer id)
    {
        this.id = id;
    }

    public String getCompanyName()
    {
        return companyName;
    }

    public void setCompanyName(String companyName)
    {
        this.companyName = companyName;
    }

    public String getJobTitle()
    {
        return jobTitle;
    }

    public void setJobTitle(String jobTitle)
    {
        this.jobTitle = jobTitle;
    }

    public String getStipend()
    {
        return stipend;
    }

    public void setStipend(String stipend)
    {
        this.stipend = stipend;
    }

    public String getLocation()
    {
        return location;
    }

    public void setLocation(String location)
    {
        this.location = location;
    }

    public Boolean getIsRemote()
    {
        return isRemote;
    }

    public void setIsRemote(Boolean isRemote)
    {
        this.isRemote = isRemote;
    }

    public String getDescription()
    {
        return description;
    }

    public void setDescription(String description)
    {
        this.description = description;
    }

    public ListingType getListingType()
    {
        return listingType;
    }

    public void setListingType(ListingType listingType)
    {
        this.listingType = listingType;
    }

    public Boolean getIsPaid()
    {
        return isPaid;
    }

    public void setIsPaid(Boolean isPaid)
    {
        this.isPaid = isPaid;
    }

    public Category getCategory()
    {
        return category;
    }

    public void setCategory(Category category)
    {
        this.category = category;
    }

    public CompanyTier getCompanyTier()
    {
        return companyTier;
    }

    public void setCompanyTier(CompanyTier companyTier)
    {
        this.companyTier = companyTier;
    }

    public Source getSource()
    {
        return source;
    }

    public void setSource(Source source)
    {
        this.source = source;
    }

    public String getSourceUrl()
    {
        return sourceUrl;
    }

    public void setSourceUrl(String sourceUrl)
    {
        this.sourceUrl = sourceUrl;
    }

    public LocalDateTime getPostedAt()
    {
        return postedAt;
    }

    public void setPostedAt(LocalDateTime postedAt)
    {
        this.postedAt = postedAt;
    }

    public LocalDateTime getDeadline()
    {
        return deadline;
    }

    public void setDeadline(LocalDateTime deadline)
    {
        this.deadline = deadline;
    }

    public LocalDateTime getScrapedAt()
    {
        return scrapedAt;
    }

    public void setScrapedAt(LocalDateTime scrapedAt)
    {
        this.scrapedAt = scrapedAt;
    }

    public Status getStatus()
    {
        return status;
    }

    public void setStatus(Status status)
    {
        this.status = status;
    }

    public LocalDateTime getLastSeenAt()
    {
        return lastSeenAt;
    }

    public void setLastSeenAt(LocalDateTime lastSeenAt)
    {
        this.lastSeenAt = lastSeenAt;
    }

    public LocalDateTime getLastCheckedAt()
    {
        return lastCheckedAt;
    }

    public void setLastCheckedAt(LocalDateTime lastCheckedAt)
    {
        this.lastCheckedAt = lastCheckedAt;
    }

    public String getNormalizedKey()
    {
        return normalizedKey;
    }

    public void setNormalizedKey(String normalizedKey)
    {
        this.normalizedKey = normalizedKey;
    }
}