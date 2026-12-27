package com.dailymarket.content.repository;

import com.dailymarket.content.domain.CurrentPage;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CurrentPageRepository extends JpaRepository<CurrentPage, CurrentPage.Key> {
    Optional<CurrentPage> findBySlugAndLanguageCode(String slug, String languageCode);
}