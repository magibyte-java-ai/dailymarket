package com.dailymarket.cart.controller;

import com.dailymarket.cart.dto.CartDtos.AddItemRequest;
import com.dailymarket.cart.dto.CartDtos.ApplyPromoResult;
import com.dailymarket.cart.dto.CartDtos.Cart;
import com.dailymarket.cart.dto.CartDtos.PromoRequest;
import com.dailymarket.cart.dto.CartDtos.RewardsRequest;
import com.dailymarket.cart.dto.CartDtos.RewardsResult;
import com.dailymarket.cart.dto.CartDtos.SelectRequest;
import com.dailymarket.cart.dto.CartDtos.SubDefaultResult;
import com.dailymarket.cart.dto.CartDtos.SubstitutionRequest;
import com.dailymarket.cart.dto.CartDtos.UpdateItemRequest;
import com.dailymarket.cart.service.CartService;
import com.dailymarket.cart.service.CartService.View;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * cart.*, promos.apply/remove, checkout.applyRewards. "Shopper" endpoints: guests send X-Cart-Id (returned by every
 * response, created by GET /cart), customers are identified by their token. Every endpoint takes the optional
 * {@code ?postcode=} (5 digits) and {@code ?method=} (delivery method id) that the storefront sends so the returned
 * cart's totals match the shopper's zone; without a method, {@code totals.shipping} is null.
 */
@RestController
@RequestMapping("/cart")
public class CartController {

    public static final String CART_HEADER = "X-Cart-Id";

    private final CartService carts;

    public CartController(CartService carts) {
        this.carts = carts;
    }

    private static Long customer(CurrentUser user) {
        return user.isAuthenticated() && user.isCustomer() ? user.userId() : null;
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String cartId, T body) {
        return ResponseEntity.ok().header(CART_HEADER, cartId).cacheControl(CacheControl.noStore()).body(ApiResponse.of(body));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Cart>> get(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                 @RequestParam(required = false) String postcode,
                                                 @RequestParam(required = false) String method) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.get(id, View.of(postcode, method)));
    }

    @PostMapping("/items")
    public ResponseEntity<ApiResponse<Cart>> addItem(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                     @RequestParam(required = false) String postcode,
                                                     @RequestParam(required = false) String method,
                                                     @Valid @RequestBody AddItemRequest body) {
        String id = carts.resolve(user, cartHeader);
        Cart cart = carts.addItem(id, customer(user), body, View.of(postcode, method));
        return ResponseEntity.created(URI.create("/cart")).header(CART_HEADER, id).cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(cart));
    }

    @PatchMapping("/items/{key}")
    public ResponseEntity<ApiResponse<Cart>> updateItem(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                        @PathVariable String key,
                                                        @RequestParam(required = false) String postcode,
                                                        @RequestParam(required = false) String method,
                                                        @Valid @RequestBody UpdateItemRequest body) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.updateItem(id, key, body, View.of(postcode, method)));
    }

    @DeleteMapping("/items/{key}")
    public ResponseEntity<ApiResponse<Cart>> removeItem(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                        @PathVariable String key,
                                                        @RequestParam(required = false) String postcode,
                                                        @RequestParam(required = false) String method) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.removeItem(id, key, View.of(postcode, method)));
    }

    @PatchMapping("/selection")
    public ResponseEntity<ApiResponse<Cart>> select(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                    @RequestParam(required = false) String postcode,
                                                    @RequestParam(required = false) String method,
                                                    @Valid @RequestBody SelectRequest body) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.select(id, body, View.of(postcode, method)));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<Cart>> clear(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                   @RequestParam(required = false) String postcode,
                                                   @RequestParam(required = false) String method) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.clear(id, View.of(postcode, method)));
    }

    @PatchMapping("/items/{key}/substitution")
    public ResponseEntity<ApiResponse<Cart>> substitution(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                          @PathVariable String key,
                                                          @RequestParam(required = false) String postcode,
                                                          @RequestParam(required = false) String method,
                                                          @Valid @RequestBody SubstitutionRequest body) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.substitution(id, key, body.substitution(), View.of(postcode, method)));
    }

    /** Returns {substitutionDefault, cart}. */
    @PutMapping("/substitution-default")
    public ResponseEntity<ApiResponse<SubDefaultResult>> substitutionDefault(CurrentUser user,
                                                                             @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                                             @RequestParam(required = false) String postcode,
                                                                             @RequestParam(required = false) String method,
                                                                             @Valid @RequestBody SubstitutionRequest body) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.substitutionDefault(id, customer(user), body.substitution(), View.of(postcode, method)));
    }

    /** Returns {cart, promo, message}. */
    @PostMapping("/promo")
    public ResponseEntity<ApiResponse<ApplyPromoResult>> applyPromo(CurrentUser user,
                                                                    @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                                    @RequestParam(required = false) String postcode,
                                                                    @RequestParam(required = false) String method,
                                                                    @Valid @RequestBody PromoRequest body) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.applyPromo(id, customer(user), body.code(), View.of(postcode, method)));
    }

    @DeleteMapping("/promo")
    public ResponseEntity<ApiResponse<Cart>> removePromo(CurrentUser user, @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                         @RequestParam(required = false) String postcode,
                                                         @RequestParam(required = false) String method) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.removePromo(id, customer(user), View.of(postcode, method)));
    }

    /** checkout.applyRewards: customers only. Returns {totals, points, wallet, cart}. */
    @PatchMapping("/rewards")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<ApiResponse<RewardsResult>> applyRewards(CurrentUser user,
                                                                   @RequestHeader(value = CART_HEADER, required = false) String cartHeader,
                                                                   @RequestParam(required = false) String postcode,
                                                                   @RequestParam(required = false) String method,
                                                                   @RequestBody RewardsRequest body) {
        String id = carts.resolve(user, cartHeader);
        return ok(id, carts.applyRewards(user.requireCustomerId(), body.usePoints(), body.useWallet(), View.of(postcode, method)));
    }
}
