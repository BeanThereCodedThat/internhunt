package com.internhunt.internhunt.repository;

import com.internhunt.internhunt.entity.ScamReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ScamReportRepository extends JpaRepository<ScamReport, Integer>
{
    List<ScamReport> findByCompanyNameContainingIgnoreCase(String companyName);

    // Used to reject a duplicate submission — same user, same company,
    // regardless of casing (a user reporting "Acme corp" shouldn't be able
    // to also file "ACME Corp" as a second report).
    boolean existsByCompanyNameIgnoreCaseAndReportedByUserId(String companyName, Integer reportedByUserId);
}