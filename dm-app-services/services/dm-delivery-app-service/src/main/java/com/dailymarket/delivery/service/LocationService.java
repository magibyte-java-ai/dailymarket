package com.dailymarket.delivery.service;

import com.dailymarket.delivery.client.CustomerClient;
import com.dailymarket.delivery.config.DeliveryProperties;
import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.DeliveryZone;
import com.dailymarket.delivery.dto.CustomerLocationResponse;
import com.dailymarket.delivery.dto.LocationView;
import com.dailymarket.delivery.dto.SetLocationRequest;
import com.dailymarket.delivery.dto.SetLocationResponse;
import com.dailymarket.delivery.dto.ZoneRef;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.LocationRepository;
import com.dailymarket.delivery.repository.ZoneMethodFeeRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** delivery.locations, delivery.setLocation and the internal customer location. */
@Service
@Transactional(readOnly = true)
public class LocationService {

    private static final Logger log = LoggerFactory.getLogger(LocationService.class);

    private final LocationRepository locations;
    private final DeliveryLookup lookup;
    private final DeliveryMethodRepository methods;
    private final ZoneMethodFeeRepository fees;
    private final CustomerClient customers;
    private final DeliveryProperties props;

    public LocationService(LocationRepository locations, DeliveryLookup lookup, DeliveryMethodRepository methods,
                           ZoneMethodFeeRepository fees, CustomerClient customers, DeliveryProperties props) {
        this.locations = locations;
        this.lookup = lookup;
        this.methods = methods;
        this.fees = fees;
        this.customers = customers;
        this.props = props;
    }

    /** delivery.locations: all locations without q; otherwise up to 8 whose name or area contains q or postcode starts with it. */
    public List<LocationView> search(String q) {
        String query = q == null ? "" : q.trim();
        if (query.length() > 60) throw ApiException.validation("q", "Search text is too long");
        List<LocationRepository.LocationRow> rows = query.isEmpty()
                ? locations.all(props.locationResultsOrDefault())
                : locations.search(query, 8);
        return rows.stream().map(r -> new LocationView(r.getName(), r.getArea(), r.getPostcode(), Boolean.TRUE.equals(r.getPopular()),
                r.getZoneCode() == null ? null : new ZoneRef(r.getZoneCode(), r.getZoneName()), r.getZoneCode() != null)).toList();
    }

    /** Guests get the resolved location back (the storefront keeps it); customers also have it saved on their profile. */
    public SetLocationResponse setLocation(CurrentUser user, SetLocationRequest req) {
        String postcode = req.postcode() == null ? "" : req.postcode().trim();
        if (!postcode.matches("^[0-9]{5}$")) throw ApiException.validation("postcode", "Postcode should be 5 digits");
        DeliveryZone zone = lookup.zoneFor(postcode)
                .orElseThrow(() -> ApiException.businessRule("OUT_OF_AREA", "Sorry, we are not available at this location yet."));
        BigDecimal standardFee = methods.findByCode(DeliveryMethod.STANDARD)
                .flatMap(m -> fees.findByZoneId(zone.getId()).stream().filter(f -> f.getDeliveryMethodId().equals(m.getId())).findFirst())
                .map(f -> f.getFee()).orElse(null);
        String name = req.name() == null || req.name().isBlank() ? postcode : req.name().trim();
        String area = req.area() == null || req.area().isBlank() ? null : req.area().trim();
        if (user.isAuthenticated() && user.isCustomer()) {
            customers.saveLocation(user.requireCustomerId(), new CustomerClient.SavedLocation(postcode, zone.getCode(), name));
        }
        return new SetLocationResponse(name, area, postcode, new ZoneRef(zone.getCode(), zone.getName()), standardFee,
                zone.getFreeDeliveryThreshold());
    }
    public CustomerLocationResponse customerLocation(long customerId) {
        CustomerClient.SavedLocation loc = customers.location(customerId)
                .orElseThrow(() -> ApiException.notFound("location of customer", customerId));
        Optional<DeliveryZone> zone = loc.postcode().matches("^[0-9]{5}$") ? lookup.zoneFor(loc.postcode()) : Optional.empty();
        return new CustomerLocationResponse(loc.postcode(), zone.map(DeliveryZone::getId).orElse(null),
                zone.map(DeliveryZone::getName).orElse(null), loc.label());
    }

    /** Read-path fallback for the fee check: no saved postcode when dm-customer-app-service is unavailable. */
    public Optional<String> savedPostcode(long customerId) {
        try {
            return customers.location(customerId).map(CustomerClient.SavedLocation::postcode);
        } catch (RuntimeException e) {
            log.warn("Customer location for {} unavailable: {}", customerId, e.getMessage());
            return Optional.empty();
        }
    }
}