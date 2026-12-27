package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.Tag;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TagRepository extends JpaRepository<Tag, Long> {
    @Query("select t from Tag t where lower(t.name) = lower(:name)")
    Optional<Tag> findByNameInsensitive(String name);
}
