package com.dailymarket.care.service;

import com.dailymarket.care.domain.ClaimItem;
import com.dailymarket.care.domain.ClaimOverview;
import com.dailymarket.care.domain.ClaimPhoto;
import com.dailymarket.care.dto.CareDtos.AdminClaim;
import com.dailymarket.care.dto.CareDtos.ClaimItemView;
import com.dailymarket.care.dto.CareDtos.ClaimView;
import com.dailymarket.care.repository.ClaimItemRepository;
import com.dailymarket.care.repository.ClaimPhotoRepository;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Builds the customer and admin claim views from claim_overviews rows plus their items and photos (two batched queries). */
@Component
public class ClaimViews {

    private final ClaimItemRepository items;
    private final ClaimPhotoRepository photos;

    public ClaimViews(ClaimItemRepository items, ClaimPhotoRepository photos) {
        this.items = items;
        this.photos = photos;
    }

    private record Details(Map<Long, List<ClaimItemView>> items, Map<Long, List<String>> photos) {
        List<ClaimItemView> itemsOf(Long id) {
            return items.getOrDefault(id, List.of());
        }

        List<String> photosOf(Long id) {
            return photos.getOrDefault(id, List.of());
        }
    }

    private Details load(List<ClaimOverview> rows) {
        List<Long> ids = rows.stream().map(ClaimOverview::getId).toList();
        if (ids.isEmpty()) return new Details(Map.of(), Map.of());
        Map<Long, List<ClaimItemView>> itemsBy = items.findByClaimIdInOrderByLineNumberAsc(ids).stream()
                .collect(Collectors.groupingBy(ClaimItem::getClaimId, LinkedHashMap::new, Collectors.mapping(ClaimViews::item, Collectors.toList())));
        Map<Long, List<String>> photosBy = photos.findByClaimIdInOrderByPositionAsc(ids).stream()
                .collect(Collectors.groupingBy(ClaimPhoto::getClaimId, Collectors.mapping(ClaimPhoto::getImageUrl, Collectors.toList())));
        return new Details(itemsBy, photosBy);
    }

    static ClaimItemView item(ClaimItem i) {
        return new ClaimItemView(i.getLineNumber(), i.getQuantity(), i.getReason(), i.getItemName(), i.getAmount());
    }

    public List<ClaimView> customer(List<ClaimOverview> rows) {
        Details d = load(rows);
        return rows.stream().map(o -> customer(o, d.itemsOf(o.getId()), d.photosOf(o.getId()))).toList();
    }

    public List<AdminClaim> admin(List<ClaimOverview> rows) {
        Details d = load(rows);
        return rows.stream().map(o -> new AdminClaim(o.getClaimNumber(), o.getOrderNumber(), o.getCustomerName(),
                o.getCustomerId() == null ? null : String.valueOf(o.getCustomerId()), d.itemsOf(o.getId()), nullToEmpty(o.getNote()),
                d.photosOf(o.getId()), o.getRequestedResolution(), o.getClaimedAmount(), o.getStatus(), refundAmount(o),
                o.getRefundDestination(), blankToNull(o.getReply()), o.getResolvedAt(), o.getCreatedAt())).toList();
    }

    static ClaimView customer(ClaimOverview o, List<ClaimItemView> items, List<String> photos) {
        return new ClaimView(o.getClaimNumber(), o.getOrderNumber(), o.getStatus(), items, nullToEmpty(o.getNote()), photos,
                o.getRequestedResolution(), o.getClaimedAmount(), refundAmount(o), blankToNull(o.getReply()), o.getCreatedAt(),
                o.getResolvedAt());
    }

    /** Open and rejected claims show 0 (the mock's refundAmount ?? 0). */
    static BigDecimal refundAmount(ClaimOverview o) {
        return o.getRefundAmount() == null ? BigDecimal.ZERO.setScale(2) : o.getRefundAmount();
    }

    /** claim_resolutions.reply is NOT NULL: "" means "no message to the customer". */
    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
