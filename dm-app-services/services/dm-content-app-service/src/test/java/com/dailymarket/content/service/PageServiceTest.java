package com.dailymarket.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.content.domain.Page;
import com.dailymarket.content.domain.PageVersion;
import com.dailymarket.content.dto.AdminPageView;
import com.dailymarket.content.dto.PageInput;
import com.dailymarket.content.repository.CurrentPageRepository;
import com.dailymarket.content.repository.PageRepository;
import com.dailymarket.content.repository.PageVersionRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PageServiceTest {

    @Mock PageRepository pages;
    @Mock PageVersionRepository versions;
    @Mock CurrentPageRepository current;
    @Mock AdminAudit audit;
    @InjectMocks PageService service;

    static final CurrentUser ADMIN = new CurrentUser(9001L, null, "Aina Rahman", Set.of("ADMIN"), Set.of("*"));

    private Page page() {
        Page page = new Page();
        page.setId(7L);
        page.setSlug("refunds");
        return page;
    }

    private static PageVersion version(String lang, int n, boolean current, String title) {
        PageVersion v = new PageVersion();
        v.setLanguageCode(lang);
        v.setVersionNumber(n);
        v.setCurrent(current);
        v.setTitle(title);
        v.setBody(title + " body");
        v.setPublishedAt(OffsetDateTime.parse("2026-11-0" + n + "T09:00:00+08:00"));
        v.setPublishedByName("Staff " + n);
        return v;
    }

    @Test
    void saveUsesTheAliasAndPublishesTheNextVersionAfterRetiringTheCurrentOne() {
        when(pages.findBySlug("returns")).thenReturn(Optional.empty());
        when(pages.findBySlug("refunds")).thenReturn(Optional.of(page()));
        when(versions.maxVersion(7L, "en")).thenReturn(3);
        when(versions.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        service.save("Returns", new PageInput("Returns", "Body\r\n", null), ADMIN);

        InOrder order = inOrder(versions);
        order.verify(versions).retireCurrent(7L, "en");
        order.verify(versions).saveAndFlush(argThat(pv -> pv.isCurrent() && pv.getVersionNumber() == 4
                && pv.getPublishedByStaffId() == 9001L && "Aina Rahman".equals(pv.getPublishedByName()) && "Body".equals(pv.getBody())));
    }

    @Test
    void translationsArePublishedOrRemoved() {
        when(pages.findBySlug("terms")).thenReturn(Optional.of(page()));
        when(versions.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(versions.findByPageIdAndLanguageCodeAndCurrentTrue(7L, "zh")).thenReturn(Optional.empty());

        service.save("terms", new PageInput("Terms", "Text", Map.of("zh", new PageInput.Translation("条款", "内容"),
                "ms", new PageInput.Translation("", "")), null), ADMIN);

        verify(versions).saveAndFlush(argThat(pv -> "zh".equals(pv.getLanguageCode()) && "条款".equals(pv.getTitle())));
        verify(versions).retireCurrent(7L, "ms");
        verify(versions, never()).saveAndFlush(argThat(pv -> "ms".equals(pv.getLanguageCode())));
    }

    @Test
    void adminViewHasTranslationsAndHistory() {
        when(pages.findBySlug("terms")).thenReturn(Optional.of(page()));
        when(versions.findTop11ByPageIdAndLanguageCodeOrderByVersionNumberDesc(7L, "en"))
                .thenReturn(List.of(version("en", 3, true, "Now"), version("en", 2, false, "Before"), version("en", 1, false, "First")));
        when(versions.findByPageIdAndLanguageCodeAndCurrentTrue(7L, "zh")).thenReturn(Optional.of(version("zh", 1, true, "条款")));

        AdminPageView v = service.admin("terms");

        assertThat(v.title()).isEqualTo("Now");
        assertThat(v.i18n()).containsOnlyKeys("zh");
        assertThat(v.versions()).extracting(AdminPageView.Version::title).containsExactly("Before", "First");
        assertThat(v.versions().getFirst().by()).isEqualTo("Staff 2");
    }

    @Test
    void badSlugIsRefused() {
        assertThatThrownBy(() -> service.save("x", new PageInput("T", "B", null), ADMIN))
                .isInstanceOf(ApiException.class);
    }
}
