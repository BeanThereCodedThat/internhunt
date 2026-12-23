package com.internhunt.internhunt.repository;

import com.internhunt.internhunt.entity.JobRequiredSkill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface JobRequiredSkillRepository extends JpaRepository<JobRequiredSkill, Integer>
{
    List<JobRequiredSkill> findByJobId(Integer jobId);

    void deleteByJobId(Integer jobId);

    // Used by MatchingService.suggestTopJobs to narrow the scoring pass down
    // to jobs that share at least one required skill with the user, rather
    // than re-scoring every ACTIVE job in the table on every request.
    @Query("SELECT DISTINCT jrs.job.id FROM JobRequiredSkill jrs WHERE jrs.skill.id IN :skillIds")
    List<Integer> findDistinctJobIdsBySkillIdIn(@Param("skillIds") List<Integer> skillIds);
}
