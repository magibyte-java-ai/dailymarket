package com.dailymarket.content.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** View current_pages: what GET /pages/:slug returns. */
@Entity
@Immutable
@Table(name = "current_pages")
@IdClass(CurrentPage.Key.class)
@Getter
public class CurrentPage {

    @Id
    @Column(columnDefinition = "citext")
    private String slug;

    @Id
    @Column(name = "language_code")
    private String languageCode;

    private String title;

    private String body;

    @Column(name = "version_number")
    private int versionNumber;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private String slug;
        private String languageCode;
    }
}