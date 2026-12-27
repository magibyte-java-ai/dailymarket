package com.dailymarket.care.controller;

import com.dailymarket.care.dto.CareDtos.ContactRequest;
import com.dailymarket.care.dto.CareDtos.ContactResult;
import com.dailymarket.care.dto.CareDtos.CreateClaimRequest;
import com.dailymarket.care.dto.CareDtos.ClaimView;
import com.dailymarket.care.dto.CareDtos.PhotoUpload;
import com.dailymarket.care.service.ClaimService;
import com.dailymarket.care.service.ContactService;
import com.dailymarket.care.service.PhotoService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** contact.send (public), claims.create / uploadPhoto / mine (customer). */
@RestController
public class CareController {

    private final ContactService contact;
    private final ClaimService claims;
    private final PhotoService photos;

    public CareController(ContactService contact, ClaimService claims, PhotoService photos) {
        this.contact = contact;
        this.claims = claims;
        this.photos = photos;
    }

    @PostMapping("/contact")
    public ResponseEntity<ApiResponse<ContactResult>> contact(@Valid @RequestBody ContactRequest body, CurrentUser user) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.of(contact.send(body, user)));
    }

    @PostMapping("/orders/{id}/claims")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<ApiResponse<ClaimView>> create(@PathVariable("id") String orderNumber,
                                                         @Valid @RequestBody CreateClaimRequest body, CurrentUser user) {
        ClaimView c = claims.create(orderNumber, user, body);
        return ResponseEntity.created(URI.create("/me/claims#" + c.id())).body(ApiResponse.of(c));
    }

    @PostMapping(value = "/claims/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<ApiResponse<PhotoUpload>> uploadPhoto(@RequestPart(value = "file", required = false) MultipartFile file) {
        PhotoUpload p = photos.upload("claims", file);
        return ResponseEntity.created(URI.create(p.url())).body(ApiResponse.of(p));
    }

    @GetMapping("/me/claims")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<List<ClaimView>> mine(@RequestParam(required = false) String orderId, CurrentUser user) {
        return ApiResponse.of(claims.mine(user, orderId));
    }
}