package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.dto.AdminProduct;
import com.dailymarket.catalog.dto.AdminProductQuery;
import com.dailymarket.catalog.dto.AdminProductsPage;
import com.dailymarket.catalog.dto.BulkProductRequest;
import com.dailymarket.catalog.dto.ImportRequest;
import com.dailymarket.catalog.dto.ImportResult;
import com.dailymarket.catalog.dto.ProductBulkResult;
import com.dailymarket.catalog.dto.ProductInput;
import com.dailymarket.catalog.service.AdminProductQueryService;
import com.dailymarket.catalog.service.ProductAdminService;
import com.dailymarket.catalog.service.ProductEditorService;
import com.dailymarket.catalog.service.ProductImportService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.products.*: the products table, the editor (list ?detail=true and save), delete, bulk actions, CSV import. */
@RestController
@RequestMapping("/admin/products")
@PreAuthorize(Permissions.CAN_CATALOG)
public class AdminProductController {

    private final AdminProductQueryService query;
    private final ProductAdminService admin;
    private final ProductEditorService editor;
    private final ProductImportService importer;

    public AdminProductController(AdminProductQueryService query, ProductAdminService admin, ProductEditorService editor,
                                  ProductImportService importer) {
        this.query = query;
        this.admin = admin;
        this.editor = editor;
        this.importer = importer;
    }

    /**
     * admin.products.list: ?q=&category=&subcategory=&status=&stock=in|low|out&lowThreshold=&source=demo|edited|added
     * &flag=deal|new|nophoto|options|promo&page=&pageSize=&sort=name,asc|price,desc|stock,asc|createdAt,desc|added,asc.
     * meta adds filtered, all, added, lowThreshold. With {@code detail=true}: the editor's products (AdminProduct)
     * for {@code ids} (comma-separated slugs).
     */
    @GetMapping
    public AdminProductsPage<?> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String subcategory,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String stock,
            @RequestParam(required = false) Integer lowThreshold,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String flag,
            @RequestParam(required = false) List<String> ids,
            @RequestParam(required = false) String detail,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sort) {
        PageQuery pq = new PageQuery(page, pageSize, sort);
        if ("true".equalsIgnoreCase(detail) || "1".equals(detail)) {
            List<String> slugs = ids == null ? List.of() : ids.stream().flatMap(s -> Arrays.stream(s.split(",")))
                    .map(String::trim).filter(s -> !s.isEmpty()).toList();
            return query.details(slugs, pq);
        }
        return query.list(new AdminProductQuery(q, category, subcategory, status, source, flag, stock, lowThreshold), pq);
    }

    /** admin.products.save: id = slug, or "new" (201 + Location). */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<AdminProduct>> save(@PathVariable String id, @Valid @RequestBody ProductInput body) {
        AdminProduct saved = editor.save(id, body);
        if ("new".equalsIgnoreCase(id)) {
            return ResponseEntity.created(URI.create("/v1/admin/products/" + saved.id())).body(ApiResponse.of(saved));
        }
        return ResponseEntity.ok(ApiResponse.of(saved));
    }

    /** admin.products.delete (409 BUILT_IN for demo products). */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        admin.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** admin.products.bulk: {action: status|delete, status?, ids} → {ok: [ids], failed: [{id, reason, message}]}. */
    @PostMapping("/bulk")
    public ApiResponse<ProductBulkResult> bulk(@RequestBody BulkProductRequest body) {
        return ApiResponse.of(admin.bulk(body.action(), body.status(), body.ids()));
    }

    /** admin.products.bulkImport (CSV) */
    @PostMapping("/import")
    public ApiResponse<ImportResult> importCsv(@Valid @RequestBody ImportRequest body, CurrentUser user) {
        return ApiResponse.of(importer.importCsv(body, user));
    }
}
