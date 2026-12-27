package com.dailymarket.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.PageQuery;
import com.dailymarket.review.client.ProductResolver;
import com.dailymarket.review.repository.ReviewCardRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminReviewServiceTest {

    @Mock ReviewCardRepository cards;
    @Mock ProductResolver products;
    @Mock ReviewAssembler assembler;
    @InjectMocks AdminReviewService service;

    private static ReviewCardRepository.AdminCounts counts() {
        return new ReviewCardRepository.AdminCounts() {
            public Long getTotal() { return 7L; }
            public Long getPublished() { return 6L; }
            public BigDecimal getAverage() { return new BigDecimal("4.17"); }
            public Long getUnreplied() { return 2L; }
            public Long getLow() { return 1L; }
            public Long getPhotos() { return 3L; }
            public Long getHidden() { return 1L; }
        };
    }

    @Test
    @SuppressWarnings("unchecked")
    void listCarriesPageMetaAndTheChipCounts() {
        when(cards.adminCounts()).thenReturn(counts());
        when(cards.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(i -> new PageImpl<>(java.util.List.of(), (Pageable) i.getArgument(1), 0));

        var page = service.list("unreplied", "fresh", 5, null, new PageQuery(2, 100, "date,desc"));

        assertThat(page.data()).isEmpty();
        assertThat(page.meta().page()).isEqualTo(2);
        assertThat(page.meta().pageSize()).isEqualTo(100);
        assertThat(page.meta().counts().all()).isEqualTo(7);
        assertThat(page.meta().counts().average()).isEqualByComparingTo("4.17");
        assertThat(page.meta().counts().unreplied()).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void anUnknownProductMatchesNothingButCatalogOutagesStillFail() {
        when(cards.adminCounts()).thenReturn(counts());
        when(cards.findAll(any(Specification.class), any(Pageable.class))).thenReturn((Page) Page.empty(PageRequest.of(0, 20)));
        when(products.bySlug("nope")).thenThrow(ApiException.notFound("Product", "nope"));
        assertThat(service.list(null, null, null, "nope", new PageQuery(null, null, null)).meta().total()).isZero();

        when(products.bySlug("down")).thenThrow(ApiException.unavailable("catalog"));
        assertThatThrownBy(() -> service.list(null, null, null, "down", new PageQuery(null, null, null)))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("DEPENDENCY_UNAVAILABLE");
    }

    @Test
    void sortsByDateOrRating() {
        assertThatThrownBy(() -> service.list(null, null, null, null, new PageQuery(1, 20, "author,asc")))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("VALIDATION_FAILED");
    }
}
