package com.dailymarket.catalog.service;

import com.dailymarket.catalog.domain.Category;
import com.dailymarket.catalog.domain.OptionGroup;
import com.dailymarket.catalog.domain.ProductImportJob;
import com.dailymarket.catalog.domain.ProductSource;
import com.dailymarket.catalog.dto.ImportRequest;
import com.dailymarket.catalog.dto.ImportResult;
import com.dailymarket.catalog.repository.CategoryRepository;
import com.dailymarket.catalog.repository.OptionGroupRepository;
import com.dailymarket.catalog.repository.ProductImportJobRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * admin.products.bulkImport: the prototype's CSV import ({@link CsvImportRules}). Rows are checked first; each good
 * row is then saved like the editor saves a product (its own transaction, then its stock to dm-inventory-app-service), so
 * one bad row never blocks the others. The outcome is stored in product_import_jobs.
 *
 * <p>A CSV row may name photo URLs ({@code image_url}); only photos already uploaded through admin.media.upload
 * can be attached (media_assets needs the file's type and size), others are skipped. Updating a product with no
 * usable photo keeps its current photos.
 */
@Service
public class ProductImportService {

    private final ProductAdminService admin;
    private final ProductEditorService editor;
    private final CategoryRepository categories;
    private final OptionGroupRepository optionGroups;
    private final ProductImportJobRepository jobs;
    private final AdminAudit audit;
    private final TransactionTemplate readTx;
    private final TransactionTemplate tx;

    public ProductImportService(ProductAdminService admin, ProductEditorService editor, CategoryRepository categories,
                                OptionGroupRepository optionGroups, ProductImportJobRepository jobs, AdminAudit audit,
                                PlatformTransactionManager txManager) {
        this.admin = admin;
        this.editor = editor;
        this.categories = categories;
        this.optionGroups = optionGroups;
        this.jobs = jobs;
        this.audit = audit;
        this.readTx = new TransactionTemplate(txManager);
        this.readTx.setReadOnly(true);
        this.tx = new TransactionTemplate(txManager);
    }

    public ImportResult importCsv(ImportRequest req, CurrentUser user) {
        if (req.csv() == null || req.csv().isBlank()) throw ApiException.validation("csv", "Choose a file or paste CSV text first.");
        CsvImportRules.Context ctx = context(req.updateExisting());
        CsvImportRules.Analysis analysis = CsvImportRules.analyse(req.csv(), ctx);
        if (analysis.fatal() != null) throw ApiException.validation("csv", analysis.fatal());

        int created = 0;
        int updated = 0;
        List<ImportResult.Failure> failed = new ArrayList<>();
        for (CsvImportRules.Row row : analysis.rows()) {
            if (row.product() == null) {
                failed.add(new ImportResult.Failure(row.line(), row.errors()));
                continue;
            }
            try {
                boolean exists = admin.exists(row.id());
                editor.save(exists ? row.id() : "new", row.product(), ProductSource.IMPORTED, false, true);
                if (exists) updated++;
                else created++;
            } catch (ApiException e) {
                failed.add(new ImportResult.Failure(row.line(), e.fields().isEmpty() ? List.of(e.getMessage()) : List.copyOf(e.fields().values())));
            } catch (DataAccessException e) {
                failed.add(new ImportResult.Failure(row.line(), List.of("This row breaks a catalogue rule: " + rootMessage(e))));
            }
        }
        int c = created;
        int u = updated;
        Long jobId = tx.execute(s -> {
            ProductImportJob job = new ProductImportJob();
            job.setStaffMemberId(user.userId() == null ? 0L : user.userId());
            job.setUpdateExisting(req.updateExisting());
            job.setStatus("completed");
            job.setCreatedCount(c);
            job.setUpdatedCount(u);
            job.setFailures(failed.stream().map(f -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("line", f.line());
                m.put("errors", f.errors());
                return m;
            }).toList());
            job.setFinishedAt(OffsetDateTime.now());
            ProductImportJob saved = jobs.save(job);
            audit.record("product.import", "product_import_job", saved.getId(),
                    "Products imported (CSV): " + c + " new, " + u + " updated, " + failed.size() + " failed",
                    Map.of("created", c, "updated", u, "failed", failed.size()));
            return saved.getId();
        });
        return new ImportResult(jobId, created, updated, failed);
    }

    private CsvImportRules.Context context(boolean updateExisting) {
        return readTx.execute(s -> {
            List<CsvImportRules.Cat> cats = new ArrayList<>();
            for (Category c : categories.findAllWithSubcategories()) {
                cats.add(new CsvImportRules.Cat(c.getSlug(), c.getName(),
                        c.getSubcategories().stream().map(x -> new CsvImportRules.Sub(x.getSlug(), x.getName())).toList()));
            }
            Map<String, List<CsvImportRules.Choice>> library = new LinkedHashMap<>();
            for (OptionGroup g : optionGroups.findAllWithChoices()) {
                library.put(g.getCode().toLowerCase(java.util.Locale.ROOT), g.getChoices().stream()
                        .map(ch -> new CsvImportRules.Choice(ch.getName(), ch.getDefaultPrice())).toList());
            }
            return new CsvImportRules.Context(cats, library, admin::exists, updateExisting);
        });
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage() == null ? "" : t.getMessage().split("\\R", 2)[0];
        return m.startsWith("ERROR: ") ? m.substring(7) : m;
    }
}
