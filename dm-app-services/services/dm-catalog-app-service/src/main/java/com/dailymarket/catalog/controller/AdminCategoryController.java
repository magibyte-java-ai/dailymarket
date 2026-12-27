package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.dto.CategoryInput;
import com.dailymarket.catalog.dto.CategoryView;
import com.dailymarket.catalog.dto.SubcategoryInput;
import com.dailymarket.catalog.service.CategoryService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** admin.categories.save/delete and admin.subcategories.save/delete. */
@RestController
@RequestMapping("/admin/categories")
@PreAuthorize(Permissions.CAN_CATALOG)
public class AdminCategoryController {

    private final CategoryService categories;

    public AdminCategoryController(CategoryService categories) {
        this.categories = categories;
    }

    /** id = category slug, or "new" (201). */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<CategoryView>> save(@PathVariable String id, @Valid @RequestBody CategoryInput body) {
        CategoryView saved = categories.save(id, body);
        if ("new".equalsIgnoreCase(id)) {
            return ResponseEntity.created(URI.create("/admin/categories/" + saved.id())).body(ApiResponse.of(saved));
        }
        return ResponseEntity.ok(ApiResponse.of(saved));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        categories.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/subcategories")
    public ResponseEntity<ApiResponse<CategoryView.SubcategoryView>> addSubcategory(
            @PathVariable String id, @Valid @RequestBody SubcategoryInput body) {
        CategoryView.SubcategoryView saved = categories.addSubcategory(id, body);
        return ResponseEntity.created(URI.create("/admin/categories/" + id + "/subcategories/" + saved.id()))
                .body(ApiResponse.of(saved));
    }

    @DeleteMapping("/{id}/subcategories/{subId}")
    public ResponseEntity<Void> deleteSubcategory(@PathVariable String id, @PathVariable String subId) {
        categories.deleteSubcategory(id, subId);
        return ResponseEntity.noContent().build();
    }
}