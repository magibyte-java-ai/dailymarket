package com.dailymarket.content.repository;

import com.dailymarket.content.domain.PageVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PageVersionRepository extends JpaRepository<PageVersion, Long> {

    @Query("select coalesce(max(v.versionNumber), 0) from PageVersion v where v.pageId = :pageId and v.languageCode = :lang")
    int maxVersion(Long pageId, String lang);

    /** Must run (and flush) before inserting the new current version: one current version per page + language. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PageVersion v set v.current = false where v.pageId = :pageId and v.languageCode = :lang and v.current = true")
    int retireCurrent(Long pageId, String lang);

    Optional<PageVersion> findByPageIdAndLanguageCodeAndCurrentTrue(Long pageId, String languageCode);

    /** Newest first (the current one and the history shown in Admin › Content). */
    List<PageVersion> findTop11ByPageIdAndLanguageCodeOrderByVersionNumberDesc(Long pageId, String languageCode);
}