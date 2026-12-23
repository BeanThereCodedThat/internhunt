package com.internhunt.internhunt.repository;

import com.internhunt.internhunt.entity.SavedSearch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SavedSearchRepository extends JpaRepository<SavedSearch, Integer>
{
    List<SavedSearch> findByUserId(Integer userId);
}
